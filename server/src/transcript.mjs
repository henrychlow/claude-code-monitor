// Only this module parses Claude Code transcript JSONL (internal format, may change on upgrade).
const s = (v) => (typeof v === "string" ? v : "");

function flatten(content) {
  if (typeof content === "string") return content;
  if (Array.isArray(content)) {
    return content.map((b) => (typeof b === "string" ? b : s(b?.text))).join("\n");
  }
  return "";
}

function blockSig(b) {
  if (b?.type === "tool_use") return `tool:${b.id ?? JSON.stringify(b.input ?? {})}`;
  if (b?.type === "text") return `text:${b.text}`;
  if (b?.type === "thinking") return `think:${b.thinking}`;
  return null;
}

export function summarizeTranscript(jsonlText, { maxActivity = 200 } = {}) {
  let title = "";
  let customTitle = null;
  let cwd = "";
  let startedAt = null;
  let turnStartedAt = null;
  let lastActivity = null;
  const activity = [];
  const wantActivity = maxActivity > 0;
  const usage = { input: 0, output: 0, cacheRead: 0, cacheWrite: 0 };
  const seenBlocks = new Map(); // message.id -> Set of block signatures
  const countedIds = new Set();
  let lastAssistantCounted = null;

  for (const raw of jsonlText.split("\n")) {
    if (!raw.trim()) continue;
    let line;
    try {
      line = JSON.parse(raw);
    } catch {
      continue; // partial/truncated line while Claude is writing
    }
    if (line.isSidechain === true) continue;
    if (line.type === "custom-title" && line.customTitle) {
      customTitle = line.customTitle;
      if (!cwd && line.cwd) cwd = line.cwd;
      continue;
    }
    const ts = line.timestamp ?? null;
    if (ts) lastActivity = ts;
    const msg = line.message ?? {};
    const content = msg.content;

    if (line.type === "user") {
      if (line.isMeta === true || msg.isMeta === true) {
        if (!cwd && line.cwd) cwd = line.cwd;
        continue;
      }
      const blocks = Array.isArray(content) ? content : [];
      const isRealPrompt = typeof content === "string" || blocks.some((b) => b?.type === "text");
      if (isRealPrompt && ts) turnStartedAt = ts;
      const promptText = (typeof content === "string" ? content : blocks.filter((b) => b?.type === "text").map((b) => s(b.text)).join("\n")).trim();
      if (isRealPrompt && wantActivity && promptText && !promptText.startsWith("<command-") && !promptText.startsWith("<local-command")) {
        activity.push({ at: ts, kind: "user", text: promptText.slice(0, 2000) });
      }
      if (!title) {
        const t = typeof content === "string" ? content : blocks.filter((b) => b?.type === "text").map((b) => s(b.text)).join(" ");
        if (t.trim() && !t.startsWith("<command-") && !t.startsWith("<local-command")) {
          title = t.replace(/\s+/g, " ").trim().slice(0, 80);
          startedAt ??= ts;
        }
      }
      for (const b of blocks) {
        if (b?.type === "tool_result" && wantActivity) {
          activity.push({
            at: ts,
            kind: "result",
            text: flatten(b.content).replace(/\s+/g, " ").trim().slice(0, 200),
            ...(b.is_error === true ? { error: true } : {}),
          });
        }
      }
    } else if (line.type === "assistant") {
      const id = msg.id;
      // One API response can span several lines sharing message.id (one block per line, usage repeated).
      let sigs = null;
      if (id) {
        sigs = seenBlocks.get(id);
        if (!sigs) {
          sigs = new Set();
          seenBlocks.set(id, sigs);
        }
      }
      const u = msg.usage;
      if (u && (!id || !countedIds.has(id))) {
        if (id) countedIds.add(id);
        usage.input += u.input_tokens ?? 0;
        usage.output += u.output_tokens ?? 0;
        usage.cacheRead += u.cache_read_input_tokens ?? 0;
        usage.cacheWrite += u.cache_creation_input_tokens ?? 0;
        lastAssistantCounted = u;
      }
      for (const b of Array.isArray(content) ? content : []) {
        const sig = blockSig(b);
        if (sigs && sig) {
          if (sigs.has(sig)) continue; // exact duplicate line / repeated block
          sigs.add(sig);
        }
        if (!wantActivity) continue;
        if (b?.type === "text" && s(b.text).trim()) {
          activity.push({ at: ts, kind: "text", text: s(b.text) });
        } else if (b?.type === "thinking" && s(b.thinking).trim()) {
          activity.push({ at: ts, kind: "thought", text: s(b.thinking) });
        } else if (b?.type === "tool_use") {
          activity.push({
            at: ts,
            kind: "tool",
            tool: s(b.name),
            text: JSON.stringify(b.input ?? {}).slice(0, 300),
          });
        }
      }
    }
    if (!cwd && line.cwd) cwd = line.cwd;
  }

  const tokens = lastAssistantCounted
    ? (lastAssistantCounted.input_tokens ?? 0) +
      (lastAssistantCounted.cache_read_input_tokens ?? 0) +
      (lastAssistantCounted.cache_creation_input_tokens ?? 0)
    : 0;
  return {
    title,
    customTitle,
    cwd,
    activity: wantActivity ? activity.slice(-maxActivity) : [],
    usage,
    context: { tokens, window: null },
    startedAt: startedAt ?? turnStartedAt ?? lastActivity,
    turnStartedAt,
    lastActivity,
  };
}
