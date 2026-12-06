package org.fusadora.codegraph.scan;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.PackageDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.fusadora.codegraph.graph.Vocabulary;
import org.springframework.stereotype.Component;

@Component
class JavaSourceScanner {
    record ScanData(Model model, int files, int types, int methods, int fields, int omittedRelationships) {
    }

    private record Source(Path path, CompilationUnit unit) {
    }

    private record DeclaredType(TypeDeclaration<?> declaration, Resource resource) {
    }

    private record DeclaredMethod(MethodDeclaration declaration, Resource resource) {
    }

    ScanData scan(Path root, String graph, String repositoryName) throws IOException {
        List<Path> paths;
        try (Stream<Path> files = Files.walk(root)) {
            paths = files.filter(path -> !Files.isSymbolicLink(path) && Files.isRegularFile(path))
                    .filter(path -> path.toString().endsWith(".java"))
                    .sorted().toList();
        }

        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE);
        JavaParser parser = new JavaParser(configuration);
        List<Source> sources = new ArrayList<>();
        Set<Path> sourceRoots = new LinkedHashSet<>();
        for (Path path : paths) {
            ParseResult<CompilationUnit> result = parser.parse(path);
            if (!result.isSuccessful() || result.getResult().isEmpty()) {
                throw new IllegalArgumentException("Could not parse " + root.relativize(path) + ": " + result.getProblems());
            }
            CompilationUnit unit = result.getResult().orElseThrow();
            sources.add(new Source(path, unit));
            Path sourceRoot = path.getParent();
            String packageName = unit.getPackageDeclaration().map(PackageDeclaration::getNameAsString).orElse("");
            if (!packageName.isEmpty()) {
                for (String ignored : packageName.split("\\.")) {
                    if (sourceRoot != null) {
                        sourceRoot = sourceRoot.getParent();
                    }
                }
            }
            if (sourceRoot != null && sourceRoot.startsWith(root)) {
                sourceRoots.add(sourceRoot);
            }
        }

        CombinedTypeSolver solver = new CombinedTypeSolver();
        solver.add(new ReflectionTypeSolver());
        for (Path sourceRoot : sourceRoots) {
            solver.add(new JavaParserTypeSolver(sourceRoot, configuration));
        }
        JavaSymbolSolver symbols = new JavaSymbolSolver(solver);
        // Units parsed lazily by JavaParserTypeSolver share this configuration and need the resolver too.
        configuration.setSymbolResolver(symbols);
        sources.forEach(source -> symbols.inject(source.unit()));

        Model model = ModelFactory.createDefaultModel();
        model.setNsPrefix("java", Vocabulary.NS);
        Resource repository = model.createResource(graph).addProperty(RDF.type, Vocabulary.type(model, "Repository"))
                .addProperty(Vocabulary.property(model, "name"), repositoryName);
        Map<String, List<Resource>> typesByName = new HashMap<>();
        Map<String, List<Resource>> methodsByKey = new HashMap<>();
        List<DeclaredType> types = new ArrayList<>();
        List<DeclaredMethod> methods = new ArrayList<>();
        int fields = 0;
        for (Source source : sources) {
            String relativePath = root.relativize(source.path()).toString().replace('\\', '/');
            Resource file = resource(model, graph, "file", relativePath)
                    .addProperty(RDF.type, Vocabulary.type(model, "SourceFile"))
                    .addProperty(Vocabulary.property(model, "path"), relativePath);
            repository.addProperty(Vocabulary.property(model, "containsFile"), file);
            String packageName = source.unit().getPackageDeclaration().map(PackageDeclaration::getNameAsString).orElse("");
            Resource pkg = resource(model, graph, "package", packageName)
                    .addProperty(RDF.type, Vocabulary.type(model, "Package"))
                    .addProperty(Vocabulary.property(model, "qualifiedName"), packageName);
            for (TypeDeclaration<?> declaration : source.unit().findAll(TypeDeclaration.class)) {
                String qualifiedName = declaration.getFullyQualifiedName().orElse(null);
                if (qualifiedName == null) {
                    continue;
                }
                String kind = switch (declaration) {
                    case ClassOrInterfaceDeclaration c when c.isInterface() -> "Interface";
                    case ClassOrInterfaceDeclaration _ -> "Class";
                    default -> "Type";
                };
                String typeKey = relativePath + ":" + qualifiedName;
                Resource type = resource(model, graph, "type", typeKey)
                        .addProperty(RDF.type, Vocabulary.type(model, kind))
                        .addProperty(Vocabulary.property(model, "name"), declaration.getNameAsString())
                        .addProperty(Vocabulary.property(model, "qualifiedName"), qualifiedName)
                        .addProperty(Vocabulary.property(model, "inPackage"), pkg);
                file.addProperty(Vocabulary.property(model, "declaresType"), type);
                types.add(new DeclaredType(declaration, type));
                typesByName.computeIfAbsent(qualifiedName, _ -> new ArrayList<>()).add(type);
                for (var member : declaration.getMembers()) {
                    if (member instanceof MethodDeclaration method) {
                        String signature = method.getSignature().asString();
                        Resource methodResource = resource(model, graph, "method", typeKey + ":" + signature)
                                .addProperty(RDF.type, Vocabulary.type(model, "Method"))
                                .addProperty(Vocabulary.property(model, "name"), method.getNameAsString())
                                .addProperty(Vocabulary.property(model, "signature"), signature);
                        type.addProperty(Vocabulary.property(model, "hasMethod"), methodResource);
                        methods.add(new DeclaredMethod(method, methodResource));
                        try {
                            methodsByKey.computeIfAbsent(method.resolve().getQualifiedSignature(), _ -> new ArrayList<>())
                                    .add(methodResource);
                        } catch (UnsolvedSymbolException | UnsupportedOperationException _) {
                            // Unresolved dependencies do not justify inventing a call target.
                        }
                    } else if (member instanceof FieldDeclaration field) {
                        for (var variable : field.getVariables()) {
                            Resource fieldResource = resource(model, graph, "field", typeKey + ":" + variable.getNameAsString())
                                    .addProperty(RDF.type, Vocabulary.type(model, "Field"))
                                    .addProperty(Vocabulary.property(model, "name"), variable.getNameAsString());
                            type.addProperty(Vocabulary.property(model, "hasField"), fieldResource);
                            fields++;
                        }
                    }
                }
            }
        }
        int omittedRelationships = 0;
        for (DeclaredType type : types) {
            if (type.declaration() instanceof ClassOrInterfaceDeclaration declaration) {
                for (ClassOrInterfaceType parent : declaration.getExtendedTypes()) {
                    if (!addResolvedType(model, type.resource(), "extendsType", parent, typesByName)) {
                        omittedRelationships++;
                    }
                }
                for (ClassOrInterfaceType parent : declaration.getImplementedTypes()) {
                    if (!addResolvedType(model, type.resource(), "implementsInterface", parent, typesByName)) {
                        omittedRelationships++;
                    }
                }
            }
        }
        for (DeclaredMethod method : methods) {
            for (MethodCallExpr call : method.declaration().findAll(MethodCallExpr.class)) {
                if (call.findAncestor(MethodDeclaration.class).orElse(null) != method.declaration()
                        || call.findAncestor(TypeDeclaration.class).orElse(null) != method.declaration().getParentNode().orElse(null)) {
                    continue;
                }
                try {
                    if (!addUnique(model, method.resource(), "calls", methodsByKey.get(call.resolve().getQualifiedSignature()))) {
                        omittedRelationships++;
                    }
                } catch (UnsolvedSymbolException | UnsupportedOperationException _) {
                    omittedRelationships++;
                }
            }
        }
        return new ScanData(model, sources.size(), types.size(), methods.size(), fields, omittedRelationships);
    }

    private static boolean addResolvedType(Model model, Resource source, String property, ClassOrInterfaceType target,
                                        Map<String, List<Resource>> typesByName) {
        try {
            return addUnique(model, source, property, typesByName.get(target.resolve().asReferenceType().getQualifiedName()));
        } catch (UnsolvedSymbolException | UnsupportedOperationException _) {
            return false;
        }
    }

    private static boolean addUnique(Model model, Resource source, String property, List<Resource> targets) {
        if (targets != null && targets.size() == 1) {
            source.addProperty(Vocabulary.property(model, property), targets.getFirst());
            return true;
        }
        return false;
    }

    private static Resource resource(Model model, String graph, String kind, String key) {
        return model.createResource(graph + "/" + kind + "/" + RepositoryIdentity.hash(key));
    }
}
