const form = document.querySelector("#chat-form");
const graph = document.querySelector("#graph");
const message = document.querySelector("#message");
const messages = document.querySelector("#messages");
const empty = document.querySelector("#empty");
const send = document.querySelector("#send");
const newChat = document.querySelector("#new-chat");
const status = document.querySelector("#status");
let history = [];
let pending = false;

function showStatus(text, isError = false) {
  status.textContent = text;
  status.classList.toggle("error", isError);
}

function addMessage(role, content) {
  const entry = document.createElement("div");
  entry.className = `message ${role}`;
  const label = document.createElement("strong");
  label.textContent = role === "user" ? "You" : "Assistant";
  const text = document.createElement("p");
  text.textContent = content;
  entry.append(label, text);
  messages.append(entry);
  messages.scrollTop = messages.scrollHeight;
}

function setPending(value) {
  pending = value;
  graph.disabled = value || history.length > 0;
  message.disabled = value;
  send.disabled = value;
  newChat.disabled = value;
}

newChat.addEventListener("click", () => {
  history = [];
  messages.replaceChildren(empty);
  empty.hidden = false;
  message.value = "";
  setPending(false);
  showStatus("");
  graph.focus();
});

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (pending) return;

  const content = message.value.trim();
  const graphUri = graph.value.trim();
  if (!content || !graphUri) {
    showStatus("Enter a graph URI and a message.", true);
    return;
  }
  const context = history.slice(-20);
  if (context.some((item) => item.content.length > 8000)) {
    showStatus("A previous answer exceeds the chat API's 8,000-character limit. Start a new chat to continue.", true);
    return;
  }

  setPending(true);
  showStatus("Waiting for the assistant...");
  try {
    const response = await fetch("/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ graph: graphUri, message: content, history: context })
    });
    const body = await response.json().catch(() => null);
    if (!response.ok) {
      throw new Error(body?.error || `Chat request failed (HTTP ${response.status}).`);
    }
    if (typeof body?.answer !== "string" || !body.answer.trim()) {
      throw new Error("The chat API returned an invalid answer.");
    }

    empty.hidden = true;
    addMessage("user", content);
    addMessage("assistant", body.answer);
    history.push({ role: "user", content }, { role: "assistant", content: body.answer });
    message.value = "";
    showStatus("");
  } catch (error) {
    showStatus(error instanceof Error ? error.message : "Chat request failed.", true);
  } finally {
    setPending(false);
    message.focus();
  }
});
