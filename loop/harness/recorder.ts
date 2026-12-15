// Session recorder: a passive Pi extension that writes what happens in a session to a JSONL file.
//
// It is loaded in every session, identically, next to formwork's own extension. It never returns a value from a handler, never calls a tool, never shows UI, so it
// cannot change what the model sees or does. It only appends lines to $RECORDER_EVENTS.
//
// Every line starts with {"type": ...} and has "t" (ms since the epoch). The shapes follow Pi's
// JSON mode (docs/json.md):
//   message_start / message_end          every message (user, assistant, toolResult, custom)
//   message_update                       only the first one of each assistant message (first token)
//   tool_execution_start / _end          every tool call, with arguments, result, isError, durationMs
//   turn_start / turn_end, agent_start / agent_end / agent_settled, session_compact
//   provider_request                     per model request: the parameters without the messages;
//                                        the system prompt and the tool declarations whenever they
//                                        change (with a hash every time)
//   provider_response                    HTTP status per response
//   ui_prompt_start / _end               a dialog of an extension (formwork's admission dialog)
//   input, session_start, session_shutdown
// tool_execution_start and _end carry "tree": a hash of the session's working tree (the files git
// tracks or would track, by content, without generated directories) just before and just after the
// call, so that the analysis can tell which source state each check observed (PROTOCOL.md §17.3).
// They also carry "files": each file's own hash, for the files that changed since the previous
// event that carried them (null: removed). The first carries every file. From these the analysis
// rebuilds the tree at every call and compares only the application's own files (scratch files
// and tests do not make a new revision of the application). Computing them reads files only.
import { execFileSync } from "node:child_process";
import { appendFileSync, mkdirSync, readFileSync } from "node:fs";
import { dirname } from "node:path";
import { createHash } from "node:crypto";
import { homedir } from "node:os";
import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

const FILE = process.env.RECORDER_EVENTS || `${homedir()}/.local/state/dev/events.jsonl`;

function write(type: string, body: Record<string, unknown>) {
	try {
		mkdirSync(dirname(FILE), { recursive: true });
		appendFileSync(FILE, JSON.stringify({ type, t: Date.now(), ...body }) + "\n");
	} catch {
		// recording must never disturb the session
	}
}

const hash = (v: unknown) => createHash("sha256").update(JSON.stringify(v ?? null)).digest("hex").slice(0, 16);

let cwd = "";

// the source, not what tools and the application generate in the workspace
const GENERATED = /(^|\/)(node_modules|target|\.cpcache|test-results|playwright-report|\.shadow-cljs|\.clj-kondo\/\.cache|\.lsp|\.nrepl-port|\.git)(\/|$)/;
const keep = (f: string) => f.length > 0 && !GENERATED.test(f);

let lastFiles = new Map<string, string>();

function snapshot(): { tree?: string; files?: Record<string, string | null> } {
	if (!cwd) return {};
	try {
		const out = execFileSync("git", ["-C", cwd, "ls-files", "-co", "--exclude-standard", "-z"],
			{ maxBuffer: 64 << 20, timeout: 10000, stdio: ["ignore", "pipe", "ignore"] });
		const h = createHash("sha256");
		const now = new Map<string, string>();
		for (const f of out.toString("utf8").split("\0").filter(keep).sort()) {
			let content: Buffer | string;
			try {
				content = readFileSync(`${cwd}/${f}`);
			} catch {
				content = "<unreadable>";
			}
			h.update(f + "\0");
			h.update(content);
			h.update("\0");
			now.set(f, createHash("sha256").update(content).digest("hex").slice(0, 16));
		}
		const files: Record<string, string | null> = {};
		for (const [f, v] of now) if (lastFiles.get(f) !== v) files[f] = v;
		for (const f of lastFiles.keys()) if (!now.has(f)) files[f] = null;
		lastFiles = now;
		return { tree: h.digest("hex").slice(0, 16), files };
	} catch {
		return {};
	}
}

export default function (pi: ExtensionAPI) {
	let awaitingFirstToken = false;
	let lastSystem = "";
	let lastTools = "";
	let requests = 0;

	pi.on("session_start", async (event, ctx) => {
		cwd = ctx.cwd;
		write("session_start", {
			reason: (event as { reason?: string }).reason,
			sessionId: ctx.sessionManager.getSessionId(),
			sessionFile: ctx.sessionManager.getSessionFile(),
			cwd: ctx.cwd,
			mode: (ctx as { mode?: string }).mode,
			hasUI: ctx.hasUI,
			pid: process.pid,
		});
	});
	pi.on("session_shutdown", async (event) => write("session_shutdown", { reason: (event as { reason?: string }).reason }));
	pi.on("input", async (event) => {
		write("input", { text: event.text, source: event.source });
	});
	pi.on("agent_start", async () => write("agent_start", {}));
	pi.on("agent_end", async () => write("agent_end", {}));
	pi.on("agent_settled", async (event) => write("agent_settled", { aborted: Boolean((event as { aborted?: boolean }).aborted) }));
	pi.on("turn_start", async (event) => write("turn_start", { turnIndex: (event as { turnIndex?: number }).turnIndex }));
	pi.on("turn_end", async (event) => write("turn_end", { turnIndex: (event as { turnIndex?: number }).turnIndex }));
	pi.on("message_start", async (event) => {
		const role = (event.message as { role?: string }).role;
		if (role === "assistant") awaitingFirstToken = true;
		write("message_start", { message: { role } });
	});
	pi.on("message_update", async () => {
		if (awaitingFirstToken) {
			awaitingFirstToken = false;
			write("message_update", {});
		}
	});
	pi.on("message_end", async (event) => write("message_end", { message: event.message }));
	pi.on("tool_execution_start", async (event) =>
		write("tool_execution_start", { toolCallId: event.toolCallId, toolName: event.toolName, args: event.args, ...snapshot() }));
	pi.on("tool_execution_end", async (event) =>
		write("tool_execution_end", {
			toolCallId: event.toolCallId,
			toolName: event.toolName,
			result: event.result,
			isError: event.isError,
			durationMs: (event as { durationMs?: number }).durationMs,
			...snapshot(),
		}));
	pi.on("session_compact", async (event) => write("session_compact", { event: event as unknown as Record<string, unknown> }));
	pi.on("ui_prompt_start", async (event) =>
		write("ui_prompt_start", { kind: (event as { kind?: string }).kind, title: (event as { title?: string }).title }));
	pi.on("ui_prompt_end", async () => write("ui_prompt_end", {}));
	pi.on("before_provider_request", (event) => {
		const payload = (event as { payload?: Record<string, unknown> }).payload ?? {};
		const { messages, tools, ...params } = payload as { messages?: Array<{ role?: string; content?: unknown }>; tools?: unknown };
		const system = Array.isArray(messages) ? messages.filter((m) => m.role === "system" || m.role === "developer") : [];
		const sh = hash(system);
		const th = hash(tools);
		requests += 1;
		write("provider_request", {
			n: requests,
			params,
			messageCount: Array.isArray(messages) ? messages.length : null,
			systemHash: sh,
			toolsHash: th,
			...(sh !== lastSystem ? { system } : {}),
			...(th !== lastTools ? { tools } : {}),
		});
		lastSystem = sh;
		lastTools = th;
	});
	pi.on("after_provider_response", (event) => write("provider_response", { status: (event as { status?: number }).status }));
}
