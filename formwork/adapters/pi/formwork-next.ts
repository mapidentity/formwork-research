// formwork extension for the Pi coding agent.
//
// What it does (nothing here needs the model to ask for it):
//   * after `edit` / `write` on a Clojure file: `formwork after-edit` — fixes unbalanced
//     delimiters when that is safe, and appends the problems the change introduced to the
//     tool result (one check per file per assistant turn, after its last edit);
//   * after `bash`: `formwork after-command` — the same check for files a command changed;
//   * after the last tool call of an assistant turn: `formwork verify` — when Clojure files
//     changed since the tests last ran, the tests are run and what is new (newly failing,
//     now passing, does not load, hangs) is appended to that tool result;
//   * tools `clj_eval` (persistent project REPL with safe reload) and `clj_test` (fresh-process
//     test run, condensed report); optionally the form-level tools.
//
// Configuration (environment):
//   FORMWORK_BIN    path of the formwork launcher (default: `formwork` on PATH)
//   FORMWORK_TOOLS  comma list of extra tools: eval,test,outline,replace-form,insert-form
//                   (default: eval,test; `none` = checks only)
//   FORMWORK_VERIFY `off` = do not run the tests automatically (default: on)
//
// Install: copy to ~/.pi/agent/extensions/formwork.ts, or run `pi -e /path/to/formwork.ts`.
import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";
import { Type } from "typebox";
import { spawn } from "node:child_process";
import { resolve } from "node:path";

import { fileURLToPath } from "node:url";

const BIN =
  process.env.FORMWORK_BIN ||
  fileURLToPath(
    new URL("../../bin/formwork", import.meta.url)
  );

const TOOLS = new Set(
	(process.env.FORMWORK_TOOLS ?? "eval,test")
		.split(",")
		.map((s) => s.trim())
		.filter((s) => s && s !== "none"),
);
const VERIFY = (process.env.FORMWORK_VERIFY ?? "on") !== "off";
const CLOJURE_FILE = /\.(clj|cljs|cljc|cljd|bb|edn)$/;
const TEST_SUMMARY = /Ran \d+ tests containing \d+ assertions/;

type Run = { code: number; out: string };

function formwork(args: string[], cwd: string, opts: { input?: string; timeoutMs?: number; signal?: AbortSignal } = {}): Promise<Run> {
	return new Promise((done) => {
		const child = spawn(BIN, args, { cwd, stdio: ["pipe", "pipe", "pipe"], signal: opts.signal });
		let out = "";
		const timer = setTimeout(() => child.kill("SIGKILL"), opts.timeoutMs ?? 120_000);
		child.stdout.on("data", (d) => (out += d));
		child.stderr.on("data", (d) => (out += d));
		child.on("error", (e) => {
			clearTimeout(timer);
			done({ code: 127, out: `formwork could not be run: ${e.message}` });
		});
		child.on("close", (code) => {
			clearTimeout(timer);
			done({ code: code ?? 137, out: out.trimEnd() });
		});
		child.stdin.on("error", () => {});
		child.stdin.end(opts.input ?? "");
	});
}

const text = (s: string) => [{ type: "text" as const, text: s }];

export default function (pi: ExtensionAPI) {
	// Edits to one file inside one assistant turn are checked once, after the last of them:
	// the intermediate states of a multi-step change are often unbalanced on purpose.
	const pending = new Map<string, number>();
	const dirty = new Set<string>();
	// The tool calls of the current assistant turn: verification runs once, after the last of them.
	let batchTotal = 0;
	const settled = new Set<string>();
	const checks = new Set<Promise<unknown>>();

	const clojurePath = (event: { toolName: string; input: unknown }, cwd: string): string | undefined => {
		if (event.toolName !== "edit" && event.toolName !== "write") return undefined;
		const p = (event.input as { path?: unknown } | undefined)?.path;
		return typeof p === "string" && CLOJURE_FILE.test(p) ? resolve(cwd, p) : undefined;
	};

	pi.on("session_start", async (_event, ctx) => {
		pending.clear();
		dirty.clear();
		await formwork(["snapshot"], ctx.cwd, { timeoutMs: 180_000 });
	});

	pi.on("turn_start", async () => {
		pending.clear();
		dirty.clear();
		settled.clear();
		checks.clear();
		batchTotal = 0;
	});

	pi.on("message_end", async (event) => {
		const m = (event as { message?: { role?: string; content?: unknown } }).message;
		if (m?.role !== "assistant" || !Array.isArray(m.content)) return;
		batchTotal = m.content.filter((c: { type?: string }) => c?.type === "toolCall").length;
		settled.clear();
	});

	// Calls that never execute (unknown tool, invalid arguments, blocked) end without a tool_result.
	pi.on("tool_execution_end", async (event) => {
		settled.add((event as { toolCallId: string }).toolCallId);
	});

	pi.on("tool_call", async (event, ctx) => {
		const path = clojurePath(event, ctx.cwd);
		if (path) pending.set(path, (pending.get(path) ?? 0) + 1);
	});

	// The check that belongs to one tool result: its note, or "" when there is nothing to say.
	const check = async (event: { toolName: string; input: unknown; isError: boolean; content: unknown[] }, cwd: string, signal?: AbortSignal): Promise<string> => {
		const path = clojurePath(event, cwd);
		if (path) {
			const left = Math.max(0, (pending.get(path) ?? 1) - 1);
			pending.set(path, left);
			if (!event.isError) dirty.add(path);
			if (left > 0 || !dirty.has(path)) return "";
			dirty.delete(path);
			return (await formwork(["after-edit", path], cwd, { signal })).out;
		}
		if (event.toolName === "bash") {
			if ([...pending.values()].some((n) => n > 0)) return ""; // an edit in this turn is still running
			const note = (await formwork(["after-command"], cwd, { signal })).out;
			// the agent ran the tests itself: remember what it saw instead of running them again
			const output = event.content.map((c) => (c as { text?: string }).text ?? "").join("\n");
			const command = String((event.input as { command?: unknown } | undefined)?.command ?? "");
			if (VERIFY && TEST_SUMMARY.test(output)) {
				await formwork(["verify", "--seen", "--command", command], cwd, { input: output, signal });
			}
			return note;
		}
		return "";
	};

	pi.on("tool_result", async (event, ctx) => {
		settled.add(event.toolCallId);
		const last = batchTotal > 0 && settled.size >= batchTotal;
		const running = check(event, ctx.cwd, ctx.signal);
		checks.add(running);
		const notes = [await running];
		if (VERIFY && last) {
			await Promise.allSettled([...checks]); // repairs of sibling results come first
			notes.push((await formwork(["verify"], ctx.cwd, { timeoutMs: 150_000, signal: ctx.signal })).out);
		}
		const extra = notes.filter((n) => n);
		if (extra.length > 0) return { content: [...event.content, ...text(extra.join("\n\n"))] };
	});

	if (TOOLS.has("eval")) {
		pi.registerTool({
			name: "clj_eval",
			label: "clj eval",
			description:
				"Evaluate Clojure code in the project's running REPL and return what it prints and the value of each form. All project and test namespaces are on the classpath; files you changed are reloaded automatically before each call, and definitions made here persist between calls. Use it to try expressions, call project functions with real data, reproduce a bug, or look things up with (doc f) and (source f). Much faster and safer than `clojure -e` in bash (no shell quoting).",
			promptSnippet: "Evaluate Clojure code in the project's running REPL",
			promptGuidelines: ["Use clj_eval to try out code and check behaviour in the running REPL instead of `clojure -e` in bash"],
			parameters: Type.Object({
				code: Type.String({
					description: "Clojure code: one or more forms, e.g. (require '[shop.cart :as cart]) (cart/add-item {} \"A1\" 2)",
				}),
				ns: Type.Optional(
					Type.String({
						description: "Namespace to evaluate in (optional, default user). Use a project namespace to call its private functions.",
					}),
				),
				timeout: Type.Optional(Type.Integer({ description: "Timeout in seconds (optional, default 30)" })),
			}),
			async execute(_id, params, signal, _onUpdate, ctx) {
				const seconds = Math.min(params.timeout ?? 30, 600);
				const args = ["eval", "--timeout", String(seconds), ...(params.ns ? ["--ns", params.ns] : [])];
				const r = await formwork(args, ctx.cwd, { input: params.code, timeoutMs: (seconds + 120) * 1000, signal });
				return { content: text(r.out || "(no output)"), details: { exit: r.code }, isError: r.code !== 0 };
			},
		});
	}

	if (TOOLS.has("test")) {
		pi.registerTool({
			name: "clj_test",
			label: "clj test",
			description:
				"Run the project's tests in a fresh process and return a condensed report: the totals plus, for each failing assertion, its location, expected/actual and the relevant stack frames.",
			promptSnippet: "Run the project's tests and get a condensed report",
			promptGuidelines: ["Use clj_test to run tests (not bash)"],
			parameters: Type.Object({
				target: Type.String({
					description:
						"What to run: `all` for every test, a test namespace (e.g. shop.cart-test), or one test var (e.g. shop.cart-test/add-item-test)",
				}),
				timeout: Type.Optional(Type.Integer({ description: "Timeout in seconds (optional, default 180)" })),
			}),
			async execute(_id, params, signal, _onUpdate, ctx) {
				const seconds = Math.min(params.timeout ?? 180, 1800);
				const r = await formwork(["test", params.target, "--timeout", String(seconds)], ctx.cwd, {
					timeoutMs: (seconds + 30) * 1000,
					signal,
				});
				return { content: text(r.out || "(no output)"), details: { exit: r.code }, isError: r.code !== 0 };
			},
		});
	}

	if (TOOLS.has("outline")) {
		pi.registerTool({
			name: "clj_outline",
			label: "clj outline",
			description:
				"Show the structure of a Clojure file (every top-level form with its line range, name, arguments and first docstring line) or of a directory (every namespace with its public names) without reading the code.",
			promptSnippet: "Show the structure of a Clojure file or directory",
			promptGuidelines: ["Use clj_outline to see what a file or directory contains before reading it"],
			parameters: Type.Object({ path: Type.String({ description: "File or directory" }) }),
			async execute(_id, params, signal, _onUpdate, ctx) {
				const r = await formwork(["outline", params.path], ctx.cwd, { signal });
				return { content: text(r.out || "(empty)"), details: { exit: r.code }, isError: r.code !== 0 };
			},
		});
	}

	if (TOOLS.has("replace-form")) {
		pi.registerTool({
			name: "clj_replace_form",
			label: "clj replace form",
			description:
				"Replace one top-level form (defn, def, defmethod, ns, ...) of a Clojure file with new code. The form is addressed by its name, so no old text has to be reproduced.",
			promptSnippet: "Replace a top-level Clojure form by name",
			promptGuidelines: ["Use clj_replace_form / clj_insert_form to rewrite or add whole definitions; use edit for small changes inside one"],
			executionMode: "sequential",
			parameters: Type.Object({
				path: Type.String({ description: "File to change" }),
				name: Type.String({ description: "Name of the form, e.g. total-price (for a defmethod: name and dispatch value, e.g. `area :circle`)" }),
				code: Type.String({ description: "The complete new form(s) that replace it" }),
			}),
			async execute(_id, params, signal, _onUpdate, ctx) {
				const r = await formwork(["replace-form", params.path, params.name], ctx.cwd, { input: params.code, signal });
				return { content: text(r.out), details: { exit: r.code }, isError: r.code !== 0 };
			},
		});
	}

	if (TOOLS.has("insert-form")) {
		pi.registerTool({
			name: "clj_insert_form",
			label: "clj insert form",
			description:
				"Insert new top-level code into a Clojure file: before or after a named form, or at the end of the file when neither is given.",
			promptSnippet: "Insert new top-level Clojure code next to a named form",
			executionMode: "sequential",
			parameters: Type.Object({
				path: Type.String({ description: "File to change" }),
				code: Type.String({ description: "The complete new form(s)" }),
				before: Type.Optional(Type.String({ description: "Insert before the form with this name" })),
				after: Type.Optional(Type.String({ description: "Insert after the form with this name" })),
			}),
			async execute(_id, params, signal, _onUpdate, ctx) {
				const where = params.before ? ["--before", params.before] : params.after ? ["--after", params.after] : [];
				const r = await formwork(["insert-form", params.path, ...where], ctx.cwd, { input: params.code, signal });
				return { content: text(r.out), details: { exit: r.code }, isError: r.code !== 0 };
			},
		});
	}
}
