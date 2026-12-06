package org.fusadora.codegraph.scan;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.ObjectId;
import org.fusadora.codegraph.graph.FusekiStore;
import org.springframework.stereotype.Service;

@Service
public class ScanService {
    private final JavaSourceScanner scanner;
    private final FusekiStore store;

    ScanService(JavaSourceScanner scanner, FusekiStore store) {
        this.scanner = scanner;
        this.store = store;
    }

    public ScanResult scan(String repositoryUrl) throws IOException, GitAPIException {
        URI uri = RepositoryIdentity.validate(repositoryUrl);
        String graph = RepositoryIdentity.graph(uri);
        Path temporary = Files.createTempDirectory("java-codegraph-");
        try {
            Path checkout = temporary.resolve("repository");
            String revision;
            try (Git git = Git.cloneRepository().setURI(uri.toASCIIString()).setDirectory(checkout.toFile())
                    .setCloneAllBranches(false).setDepth(1).setTimeout(120).call()) {
                ObjectId head = git.getRepository().resolve("HEAD");
                if (head == null) {
                    throw new IOException("Repository has no HEAD commit");
                }
                revision = head.name();
            }
            String name = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1);
            JavaSourceScanner.ScanData data = scanner.scan(checkout, graph, name);
            store.replaceGraph(graph, data.model());
            return new ScanResult(uri.toASCIIString(), revision, graph, data.files(), data.types(), data.methods(), data.fields(),
                    data.omittedRelationships());
        } finally {
            try (Stream<Path> paths = Files.walk(temporary)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    public record ScanResult(String repositoryUrl, String revision, String graph, int files, int types, int methods, int fields,
                      int omittedRelationships) {
    }
}
