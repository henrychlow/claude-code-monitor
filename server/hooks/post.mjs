export async function postHook(
  pathname,
  { host = process.env.CLAUDE_OFFICE_HOST || "100.x.y.z", port = process.env.CLAUDE_OFFICE_PORT || "8765", timeoutMs = 290_000 } = {},
) {
  try {
    const body = await new Promise((resolve) => {
      let d = "";
      process.stdin.setEncoding("utf8");
      process.stdin.on("data", (c) => (d += c));
      process.stdin.on("end", () => resolve(d));
      process.stdin.on("error", () => resolve(d));
    });
    const res = await fetch(`http://${host}:${port}${pathname}`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body,
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (res.status === 200) {
      const text = await res.text();
      if (text) process.stdout.write(text);
    }
  } catch {
    // server down/unreachable: print nothing so Claude falls back to its normal flow
  }
}
