# Knowledge Graph & Ontology Lab

Local Docker environment for experimenting with RDF using Apache Jena Fuseki, graph workflows, and local LLMs.

## Quick Start
1. On Apple Silicon macOS, install Java 25, Maven, [Task](https://taskfile.dev/),
   and OrbStack (or another compatible Docker engine). Ensure Maven uses Java 25
   (`mvn -version`) and the Docker engine is running.
2. Build the Java application and start the native model server and containers:
   `task up`
   The first run downloads a pinned llama.cpp release and a roughly 2.5 GB
   Qwen3 4B quantized model, verifies their SHA-256 checksums, and waits
   for the services. Downloads require internet access and free disk space.
3. Open **Fuseki**: http://localhost:3030
4. Open **Java application API**: http://localhost:8080/swagger-ui/index.html
5. Open **MCP Inspector**: http://localhost:6274
6. Open **Repository Chat**: http://localhost:8080/chat/index.html
7. Open **RDF Graph Explorer**: http://localhost:8080/graph/index.html

## Java source ontology

See the [Java source ontology documentation](ontologies/java-source.readme.md).

## RDF with Fuseki

Fuseki runs on Java 25 in a non-root distroless container and starts with a
persistent, initially empty `codegraph` dataset. The web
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

The ontology is not automatically loaded into Fuseki. The scanner below stores
repository data in named graphs; it does not load the ontology itself. Fuseki data persists across `task down`;
`task clean` removes its volume. The host port is bound to loopback. Dataset
queries and updates are unauthenticated, so only connect trusted containers to
the Compose network and do not expose this lab configuration publicly.

### Visualize a scanned graph

Open the [graph explorer](http://localhost:8080/graph/index.html), select a
scanned repository (or paste its graph URI), and choose **Show graph**. Arrows
show RDF predicates from subject to object. Click a node to see its full value,
use the zoom buttons and scrollbars to navigate, or expand the triples table.
The read-only view loads at most 80 triples at a time; use Previous and Next
to browse further pages. A page may not show all relationships of a node, and
the view is not a visualization of the separate ontology in the default graph.
The repository selector lists up to 200 repositories; a graph URI can also be
entered manually. Graphs are read from Fuseki and rendered locally in the browser.

## Java scanner and MCP server

The Spring Boot / Spring AI application scans public HTTPS Git repositories and
provides an MCP tool for reading the resulting graph. Building it requires
Java 25 and Maven; running it locally also requires a Fuseki `codegraph` dataset.

The application lives in `ontology-app/`. Its Java packages separate the REST
API (`api`), repository scanning (`scan`), RDF/Fuseki access (`graph`),
MCP tools (`mcp`), and repository chat (`chat`).

`task build` runs the tests and packages the application locally into
`ontology-app/target/`. `task up` runs this build first, then builds and starts the
containers, waits for Fuseki and the API to be ready, and exposes the API and
MCP server at `http://localhost:8080`. The Docker image only copies the
resulting JAR into a non-root Java 25 distroless runtime; it does not run Maven
or include a shell. The container connects to
`http://fuseki:3030/codegraph`. Run `task up` again after changing the Java
source to rebuild the JAR and image.

The container health check probes `http://127.0.0.1:8080/v3/api-docs` from
inside the container; loopback refers to that container, not the host. It uses
`SERVER_PORT` when set. Set `HEALTHCHECK_URL` in the container environment to
override the full probe URL for a different bind address, context path, or
HTTPS setup. This probe checks the HTTP API documentation endpoint, not
Fuseki or the LLM backend.

To run it locally for development instead, stop the Compose `ontology-app`
service, start Fuseki, and run:

```sh
docker compose stop ontology-app
docker compose up -d --wait fuseki
mvn -f ontology-app/pom.xml spring-boot:run
```

When run locally, it binds to `127.0.0.1:8080` and connects to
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
The MCP tool queries the new vocabulary only.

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
The `listRepositoryTypes` and `describeJavaType` tools query a specific graph
and return up to 100 types or facts. `countRepositoryTypes` returns exact counts
of indexed class, interface and other type declarations for that graph, without
the list limit. Classes exclude interfaces and other types (such as records and
enums in this ontology).
The MCP Inspector at http://localhost:6274 is configured to connect over SSE
to `http://ontology-app:8080/sse` inside the Compose network. Use its UI to
connect, list tools, and call `listJavaTypes`. The preconfigured server list
is read-only; Inspector credentials and other state are not persisted when the
container is recreated. The Inspector is a local developer tool; do not expose
it to untrusted networks or users.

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

### Chat with a scanned repository

Open http://localhost:8080/chat/index.html, enter a public HTTPS repository URL and click **Scan**
(the graph is filled in and a new chat starts), or paste an existing `graph` URI.
Rescanning replaces that repository's graph.
The page keeps the conversation in memory for follow-up questions; refreshing
or selecting **New chat** clears it. The graph is fixed until a new chat is
started. Only the latest 20 messages are sent as context.
Chat receives the repository's complete declaration counts and a sample of
up to 20 types; its type and fact lists are limited and are not the full source.

Chat uses the OpenAI-compatible chat completions API, including function
calling. By default it connects to the project-managed native llama.cpp
server. Configure a different compatible backend using:

| Environment variable | Purpose | Default |
| --- | --- | --- |
| `LLM_BASE_URL` | Server root | `http://localhost:18081` locally; `http://host.docker.internal:18081` in Compose |
| `LLM_COMPLETIONS_PATH` | Chat completions path appended to the root | `/v1/chat/completions` |
| `LLM_MODEL` | Model name | `local-java` |
| `LLM_API_KEY` | Bearer API key | `local` (placeholder; the native server does not require a key) |

For example, OpenAI uses `LLM_BASE_URL=https://api.openai.com`,
`LLM_COMPLETIONS_PATH=/v1/chat/completions`, and requires an appropriate
`LLM_MODEL` and `LLM_API_KEY`. Set variables in the shell or
the local `.env` file for Compose; do not commit credentials. The selected
model and provider must support OpenAI-compatible tool calls. Native server setup
and startup are skipped by `task up` when `LLM_BASE_URL` points to a different
backend; provision that backend and its model separately. For a locally run
Java app, start the native server with `task llm-up`. The former
`OLLAMA_BASE_URL` and `OLLAMA_MODEL` settings are no longer used.

Use the `graph` value returned by `POST /api/scans`:

```sh
curl --fail-with-body http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{
    "graph": "GRAPH_URI_FROM_SCAN",
    "message": "What classes and methods are in this repository?",
    "history": []
  }'
```

The response is `{"answer":"..."}`. Chat is stateless: send previous
`{"role":"user","content":"..."}` and `{"role":"assistant","content":"..."}`
messages in `history` for follow-up questions. History is optional, capped at
20 messages; each message is limited to 8,000 characters. Invalid requests
return 400, an unknown repository graph returns 404, and a backend failure
returns 502.

For each request, the application connects to its own MCP SSE endpoint via
loopback, retrieves up to 20 types, and allows up to two rounds of
repository-scoped MCP tool calls before requesting a final answer. The graph is fixed by the API,
not selected by the model. The MCP connection requires the application to be
reachable on `127.0.0.1` at its configured server port. These tools expose
indexed declarations and resolved relationships, not source text or runtime
behavior; answers can be incomplete or incorrect, particularly for large
repositories and small models. Verify important results against the source.
Repository data and conversation history are sent to the configured LLM
service; use a trusted endpoint. Do not send sensitive data to an untrusted
model service.

**Trust boundary:** The application and Fuseki are unauthenticated and are
intended for local, trusted use only. The scanner accepts HTTPS URLs but does
not verify that their hosts are public or block redirects to internal services.
Do not expose the API to untrusted users or scan untrusted repositories in an
environment with sensitive network access. The scanner does not execute
repository code. Private repositories and credential-bearing URLs are not
supported.

## Local LLM API

`task up` installs and starts llama.cpp natively on Apple Silicon macOS,
using Metal and the pinned [Qwen3 4B Instruct 2507 Q4_K_M model](https://huggingface.co/bartowski/Qwen_Qwen3-4B-Instruct-2507-GGUF)
(subject to its license). It uses one
inference slot, four CPU threads, and a 16,384-token context to limit resource
use. Inference still consumes CPU and unified memory; large prompts can
exceed the context, and this small model can make mistakes or fail to call
tools. Containers reach the loopback-bound server through OrbStack's
`host.docker.internal`; other Docker engines must support host access to
loopback services. The server is unauthenticated: local processes and
containers with host access can use it, so run only trusted applications.
Browser CORS access is restricted to same-origin requests and
`http://host.docker.internal:18081`, which also permits the container's host
header.

Call the OpenAI-compatible chat endpoint from the host:

```sh
curl http://localhost:18081/v1/chat/completions \
  -H 'Content-Type: application/json' \
  -d '{"model":"local-java","messages":[{"role":"user","content":"Hello!"}]}'
```

The runtime, model, and logs live in the ignored `.llama/` project directory.
The previously downloaded Llama 3.2 1B model remains there until removed.
If a server is already running a different model, run `task llm-down` before
starting the new one.
`task down` stops the project-managed server and preserves those files.
`task clean` stops it and removes that entire directory, Compose images and
containers, and the Fuseki data volume. Other llama.cpp installations and
external models are not removed. The next `task up` downloads the runtime and
model again. To use a different model, configure a separate compatible backend
with the variables above.

## Task Commands
- `task up` - build, set up and start the native LLM, and start the containers
- `task build` - test and package the Java application locally
- `task llm-setup` - download and verify the project-managed runtime and model
- `task llm-up` / `task llm-down` - start / stop the project-managed server
- `task down` - stop the server and remove containers and networks, preserving data
- `task clean` - remove containers, images, **Fuseki data**, and the project-managed runtime, model, and logs
