const form = document.querySelector("#graph-form");
const repositories = document.querySelector("#repositories");
const graph = document.querySelector("#graph");
const status = document.querySelector("#status");
const page = document.querySelector("#page");
const previous = document.querySelector("#previous");
const next = document.querySelector("#next");
const svg = document.querySelector("#graph-svg");
const detail = document.querySelector("#detail");
const table = document.querySelector("#triples");
const ns = "http://www.w3.org/2000/svg";
let offset = 0;
let pageSize = 80;
let zoom = 1;
let currentGraph = "";

function showStatus(text, error = false) {
  status.textContent = text;
  status.classList.toggle("error", error);
}

async function getJson(url) {
  const response = await fetch(url);
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.error || body?.detail || `Request failed (HTTP ${response.status}).`);
  }
  return response.json();
}

async function loadRepositories() {
  try {
    const result = await getJson("/api/graph/repositories");
    for (const repo of result.repositories) {
      const option = document.createElement("option");
      option.value = repo.graph;
      option.textContent = `${repo.name} — ${repo.graph}`;
      repositories.append(option);
    }
    if (result.truncated) showStatus("Only the first 200 repositories are listed; paste another graph URI below.");
    else if (!result.repositories.length) showStatus("No scanned repositories found. Scan one in Repository chat first.");
    if (graph.value) repositories.value = graph.value;
  } catch (error) {
    showStatus(`Could not load repositories: ${error.message}`, true);
  }
}

repositories.addEventListener("change", () => { graph.value = repositories.value; });
graph.value = new URLSearchParams(location.search).get("graph") || "";
loadRepositories();

function termKey(term) {
  return JSON.stringify([term.type, term.value, term.language, term.datatype]);
}

function termText(term) {
  if (term.type === "blank") return `_:${term.value}`;
  if (term.type !== "literal") return term.value;
  return `"${term.value}"${term.language ? `@${term.language}` : term.datatype ? `^^${term.datatype}` : ""}`;
}

function shortUri(uri) {
  const parts = uri.split(/[#/]/);
  const last = parts[parts.length - 1] || uri;
  return /^[a-f0-9]{64}$/.test(last) ? `${parts[parts.length - 2]}:${last.slice(0, 7)}` : last;
}

function element(name, attributes = {}) {
  const result = document.createElementNS(ns, name);
  for (const [key, value] of Object.entries(attributes)) result.setAttribute(key, value);
  return result;
}

function render(result) {
  const nodes = new Map();
  const edges = [];
  table.replaceChildren();
  for (const triple of result.triples) {
    for (const term of [triple.subject, triple.object]) {
      const key = termKey(term);
      if (!nodes.has(key)) nodes.set(key, { term, key, index: nodes.size });
    }
    edges.push({ source: nodes.get(termKey(triple.subject)), target: nodes.get(termKey(triple.object)), predicate: triple.predicate });
    const row = table.insertRow();
    for (const text of [termText(triple.subject), triple.predicate, termText(triple.object)]) row.insertCell().textContent = text;
  }

  const items = [...nodes.values()];
  const width = Math.max(1400, Math.ceil(Math.sqrt(items.length)) * 190);
  const height = Math.max(1000, Math.ceil(Math.sqrt(items.length)) * 150);
  const radius = Math.min(width, height) * .37;
  items.forEach((node, i) => {
    const angle = 2 * Math.PI * i / Math.max(items.length, 1);
    node.x = width / 2 + radius * Math.cos(angle);
    node.y = height / 2 + radius * Math.sin(angle);
  });
  svg.replaceChildren();
  svg.setAttribute("viewBox", `0 0 ${width} ${height}`);
  svg.dataset.width = width;
  svg.dataset.height = height;
  const defs = element("defs");
  const marker = element("marker", { id: "arrow", viewBox: "0 0 10 10", refX: "9", refY: "5", markerWidth: "6", markerHeight: "6", orient: "auto-start-reverse" });
  marker.append(element("path", { d: "M 0 0 L 10 5 L 0 10 z", fill: "#8293a9" }));
  defs.append(marker);
  svg.append(defs);
  for (const edge of edges) {
    const { source: a, target: b } = edge;
    const dx = b.x - a.x, dy = b.y - a.y;
    const distance = Math.hypot(dx, dy) || 1;
    const path = a === b
      ? `M ${a.x - 12} ${a.y - 17} C ${a.x - 60} ${a.y - 75}, ${a.x + 60} ${a.y - 75}, ${a.x + 12} ${a.y - 17}`
      : `M ${a.x + dx / distance * 23} ${a.y + dy / distance * 23} L ${b.x - dx / distance * 23} ${b.y - dy / distance * 23}`;
    svg.append(element("path", { d: path, class: "edge", "marker-end": "url(#arrow)" }));
    const text = element("text", { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 - (a === b ? 55 : 4), class: "edge-label" });
    text.textContent = shortUri(edge.predicate);
    svg.append(text);
  }
  for (const node of items) {
    const label = node.term.type === "uri" && Object.hasOwn(result.labels, node.term.value)
      ? result.labels[node.term.value]
      : node.term.type === "uri" ? shortUri(node.term.value) : termText(node.term);
    const group = element("g", { class: `node ${node.term.type}`, tabindex: "0", role: "button", "aria-label": label });
    group.append(element("circle", { cx: node.x, cy: node.y, r: 22 }));
    const text = element("text", { x: node.x, y: node.y + 38 });
    text.textContent = label.length > 32 ? `${label.slice(0, 29)}...` : label;
    group.append(text);
    const select = () => { detail.textContent = `${label}\n${termText(node.term)}`; };
    group.addEventListener("click", select);
    group.addEventListener("keydown", (event) => {
      if (event.key === "Enter" || event.key === " ") { event.preventDefault(); select(); }
    });
    svg.append(group);
  }
  const canvas = document.querySelector("#canvas");
  zoom = Math.min(1, canvas.clientWidth / width, canvas.clientHeight / height);
  resize();
  detail.textContent = "Select a node to see its full value.";
}

function resize() {
  svg.setAttribute("width", Number(svg.dataset.width || 1400) * zoom);
  svg.setAttribute("height", Number(svg.dataset.height || 1000) * zoom);
}

async function loadGraph(newOffset) {
  const selected = graph.value.trim();
  if (!selected) { showStatus("Select a repository or enter a graph URI.", true); return; }
  form.querySelectorAll("button, input, select").forEach((control) => { control.disabled = true; });
  showStatus("Loading graph...");
  try {
    const params = new URLSearchParams({ graph: selected, offset: newOffset });
    const result = await getJson(`/api/graph?${params}`);
    currentGraph = selected;
    offset = result.offset;
    pageSize = result.pageSize;
    render(result);
    page.textContent = result.triples.length ? `Triples ${offset + 1}–${offset + result.triples.length}${result.hasMore ? " (more available)" : ""}` : "No triples on this page.";
    showStatus(result.hasMore ? "Showing one page, not the entire repository graph." : "Graph loaded.");
    previous.dataset.enabled = String(offset > 0);
    next.dataset.enabled = String(result.hasMore);
  } catch (error) {
    showStatus(`Could not load graph: ${error.message}`, true);
  } finally {
    form.querySelectorAll("button, input, select").forEach((control) => { control.disabled = false; });
    previous.disabled = previous.dataset.enabled !== "true";
    next.disabled = next.dataset.enabled !== "true";
  }
}

form.addEventListener("submit", (event) => { event.preventDefault(); loadGraph(0); });
previous.addEventListener("click", () => { graph.value = currentGraph; loadGraph(Math.max(0, offset - pageSize)); });
next.addEventListener("click", () => { graph.value = currentGraph; loadGraph(offset + pageSize); });
document.querySelector("#zoom-in").addEventListener("click", () => { zoom = Math.min(zoom * 1.25, 3); resize(); });
document.querySelector("#zoom-out").addEventListener("click", () => { zoom = Math.max(zoom / 1.25, .05); resize(); });
