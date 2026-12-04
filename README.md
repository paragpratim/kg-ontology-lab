# Knowledge Graph & Ontology Lab

Local Docker environment for experimenting with RDF using Apache Jena Fuseki, Neo4j, graph workflows, and local LLMs.

## Quick Start
1. Copy the example environment variables into a `.env` file if needed, then start containers:
   `task up`
   This waits for the services and downloads `llama3.2:3b` if it is missing.
   The initial download requires internet access and several GB of disk space.
2. Open **Neo4j Browser**: http://localhost:7474
3. Open **Fuseki**: http://localhost:3030
4. Optionally seed the sample Java repository property graph in Neo4j:
   `task seed`

The project reads credentials from the local `.env` file, so keep `NEO4J_USER` and `NEO4J_PASSWORD` there instead of hardcoding them in the docs.

## Java source ontology

See the [Java source ontology documentation](ontologies/java-source.readme.md).
The seed creates a fictional repository using matching labels, properties, and
relationships. It writes Neo4j nodes directly; it does not import the ontology.
Running it again reuses the sample nodes and relationships. Existing governance
data from the old seed is not removed.

## RDF with Fuseki

Fuseki starts with a persistent, initially empty `codegraph` dataset. The web
UI is at http://localhost:3030, and the SPARQL query endpoint is
`http://localhost:3030/codegraph/query` (or
`http://fuseki:3030/codegraph/query` from the Compose network). Other
applications can use the dataset's update and Graph Store HTTP endpoints.

To load the Java ontology into the default graph:

```sh
curl --fail-with-body -X POST \
  -H 'Content-Type: text/turtle' \
  --data-binary @ontologies/java-source.ttl \
  'http://localhost:3030/codegraph/data?default'
```

In the Fuseki UI, select `codegraph` and run, for example:

```sparql
SELECT ?subject ?predicate ?object
WHERE { ?subject ?predicate ?object }
LIMIT 25
```

Fuseki and Neo4j are separate stores: `task seed` only writes to Neo4j. The
ontology is not automatically loaded into Fuseki. The scanner below stores
repository data in named graphs; it does not load the ontology itself. Fuseki data persists across `task down`;
`task clean` removes its volume. The host port is bound to loopback. Dataset
queries and updates are unauthenticated, so only connect trusted containers to
the Compose network and do not expose this lab configuration publicly.

## Java scanner and MCP server

The Spring Boot / Spring AI application scans public HTTPS Git repositories and
provides an MCP tool for reading the resulting graph. It requires Java 25,
Maven, and a running Fuseki `codegraph` dataset.

The application lives in `ontology-app/`. Its Java packages separate the REST
API (`api`), repository scanning (`scan`), RDF/Fuseki access (`graph`), and
MCP tools (`mcp`).

```sh
docker compose up -d --wait fuseki
mvn -f ontology-app/pom.xml spring-boot:run
```

By default the application binds to `127.0.0.1:8080` and connects to
`http://localhost:3030/codegraph`. Set `FUSEKI_DATASET_URL` to use another
dataset. Submit a scan using the repository's HTTPS clone URL:

The OpenAPI JSON is available at http://localhost:8080/v3/api-docs, and
Swagger UI at http://localhost:8080/swagger-ui/index.html.

```sh
curl --fail-with-body http://localhost:8080/api/scans \
  -H 'Content-Type: application/json' \
  -d '{"repositoryUrl":"https://github.com/OWNER/REPOSITORY.git"}'
```

The request runs synchronously. The response includes the cloned HEAD commit,
named graph URI, declaration counts, and `omittedRelationships`, the number
of examined inheritance references or method calls that could not be linked
to a unique declaration in the scan. Clone, parse, and Fuseki errors fail the
request. The existing graph is only replaced after the clone and all source
files have been parsed successfully.

The graph URI is derived from the HTTPS URL. Re-scanning the **same URL**
replaces that graph, including removing stale triples; other repository graphs
and the ontology in the default graph are untouched. Different URL spellings
(such as with or without `.git`) produce separate graphs. A repository with no
Java files produces an empty repository graph, replacing any previous scan for
that URL. Concurrent scans of the same URL can finish out of order.

The vocabulary and instance namespaces now use `https://fusadora.org/`.
Graphs created with the former `https://example.org/` namespace are not
automatically migrated or removed: even a scan of the same repository creates
a new graph URI. Re-scan repositories and load the updated ontology as needed;
the old graphs and ontology triples remain until explicitly migrated or removed.
The MCP tool queries the new vocabulary only. The Neo4j sample seed uses
separate example instance identifiers and is unchanged.

The scanner models files, packages, declared classes, interfaces, other types,
methods and fields using `ontologies/java-source.ttl`. It records resolvable
inheritance and calls to uniquely identified methods declared within the
repository. It does not build the project, fetch Java dependencies, scan Git
submodules or resolve every Java construct; external, unresolved, or ambiguous
targets are omitted. Constructors, runtime dispatch, and calls outside method
bodies are not modeled. Overloads have distinct signatures; signatures use
the parameter type spelling in the source.

The MCP server uses SSE at `http://localhost:8080/sse` (messages are sent to
`/mcp/message`). Configure an MCP client that supports the HTTP/SSE transport
to connect to that URL. Its initial `listJavaTypes` tool accepts an integer
`limit` from 1 to 100 and returns each type's graph, qualified name and kind.
For example, the same data can be queried directly in Fuseki:

```sparql
PREFIX java: <https://fusadora.org/kg-ontology-lab/java#>
SELECT ?graph ?name WHERE {
  GRAPH ?graph {
    ?file java:declaresType ?type .
    ?type java:qualifiedName ?name .
  }
}
ORDER BY ?graph ?name
```

**Trust boundary:** The application and Fuseki are unauthenticated and are
intended for local, trusted use only. The scanner accepts HTTPS URLs but does
not verify that their hosts are public or block redirects to internal services.
Do not expose the API to untrusted users or scan untrusted repositories in an
environment with sensitive network access. The scanner does not execute
repository code. Private repositories and credential-bearing URLs are not
supported.

## Local LLM API

Ollama serves `llama3.2:3b` after `task up`. Its API is available at
`http://localhost:11434` from this computer and at `http://ollama:11434`
from containers on the Compose network. Other containers can join the Compose
network to use the same address. The host port is bound to loopback, not the local network.
The API has no authentication; only connect trusted containers to the network.

For example, call the OpenAI-compatible chat endpoint from the host:

```sh
curl http://localhost:11434/v1/chat/completions \
  -H 'Content-Type: application/json' \
  -d '{"model":"llama3.2:3b","messages":[{"role":"user","content":"Hello!"}]}'
```

OpenAI-compatible clients can use `http://localhost:11434/v1` as their base
URL (or `http://ollama:11434/v1` inside the Compose network). If a client
requires an API key, use any placeholder; Ollama does not authenticate it.
To use another model, run `docker compose exec ollama ollama pull MODEL` and
specify that model in requests. Models persist in a Docker volume across
`task down`, but `task clean` removes them. Docker on macOS runs Ollama
without GPU acceleration, so inference may be slow.

## Task Commands
- `task up` - start the services, wait until healthy, and download the default LLM if missing
- `task llm-pull` - download the default LLM if missing (Ollama must be running)
- `task seed` - load the sample Java repository graph into Neo4j
- `task down` - stop and remove containers and networks
- `task clean` - remove containers, images, volumes (including Fuseki data and LLM models), and generated Neo4j artifacts
