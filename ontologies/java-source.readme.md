# Java source repository ontology

[`java-source.ttl`](java-source.ttl) defines a small OWL vocabulary for describing
Java source code as a knowledge graph. Its namespace,
`https://example.org/kg-ontology-lab/java#`, is a lab placeholder, not a hosted
vocabulary. The file defines the schema; it does not contain a repository's
source-code data.

## Classes

| Class | Represents |
| --- | --- |
| `Repository` | A source code repository. |
| `SourceFile` | A Java source file in a repository. |
| `Package` | A Java package. |
| `Type` | A Java type. |
| `Class` | A Java class; a subclass of `Type`. |
| `Interface` | A Java interface; a subclass of `Type`. |
| `Method` | A Java method. |
| `Field` | A Java field. |

## Relationships

| Property | From | To | Meaning |
| --- | --- | --- | --- |
| `containsFile` | `Repository` | `SourceFile` | The repository contains the file. |
| `declaresType` | `SourceFile` | `Type` | The file declares the type. |
| `inPackage` | `Type` | `Package` | The type belongs to the package. |
| `hasMethod` | `Type` | `Method` | The type has the method. |
| `hasField` | `Type` | `Field` | The type has the field. |
| `extendsType` | `Type` | `Type` | A class extends a class, or an interface extends an interface. |
| `implementsInterface` | `Class` | `Interface` | The class implements the interface. |
| `calls` | `Method` | `Method` | The method contains a call to another method. |

## Attributes

- `name`: a name, such as a repository, method, or field name.
- `qualifiedName`: the fully qualified name of a package or type.
- `path`: a source file's path relative to its repository.
- `signature`: a method name and parameter types, distinguishing overloads
  within a type.

All four attributes have string values. The ontology does not define a
uniqueness rule or a scheme for instance identifiers; an importer must choose
stable identifiers that distinguish repositories and overloaded methods.

## Example

The following illustrates instance data that could be produced from source
code; it is not included in the ontology itself:

```turtle
@prefix java: <https://example.org/kg-ontology-lab/java#> .
@prefix ex: <https://example.org/example-repository#> .

ex:repo a java:Repository ;
    java:name "example-repository" ;
    java:containsFile ex:serviceFile .

ex:serviceFile a java:SourceFile ;
    java:path "src/main/java/com/example/OrderService.java" ;
    java:declaresType ex:orderService .

ex:orderService a java:Class ;
    java:qualifiedName "com.example.OrderService" ;
    java:inPackage ex:examplePackage ;
    java:hasMethod ex:placeOrder .

ex:examplePackage a java:Package ;
    java:qualifiedName "com.example" .

ex:placeOrder a java:Method ;
    java:name "placeOrder" ;
    java:signature "placeOrder(java.lang.String)" .
```

This graph can answer questions such as which files a repository contains,
which types are in a package, or which methods call a particular method, once
the relevant facts have been populated.

## Use and limitations

The ontology is mounted into Neo4j at
`/var/lib/neo4j/import/ontologies/java-source.ttl` and into Jupyter at
`/home/jovyan/ontologies/java-source.ttl`. It is not automatically imported.
See the [Fuseki instructions](../README.md#rdf-with-fuseki) for loading it as RDF.
Run `task seed` from the project root to create the fictional graph in
[`init/01_java_source_kg.cypher`](../init/01_java_source_kg.cypher). This
creates Neo4j property graph nodes directly using the vocabulary's local names;
it does not import RDF or enforce the ontology.

OWL domain and range statements support inference, not strict validation of
extracted data. For example, `extendsType` describes intended Java usage but
does not enforce Java inheritance rules. The vocabulary also does not model
every Java construct, provenance, repository versions, or runtime call behavior.
