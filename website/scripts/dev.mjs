// Run from the website directory with the documentation virtualenv activated.
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import { once } from "node:events";

const root = fileURLToPath(new URL("../../", import.meta.url));
const children = [];
function run(program, args, cwd) {
  const child = spawn(program, args, { cwd, stdio: "inherit" });
  children.push(child);
  child.on("error", error => { console.error(error.message); stop(1); });
  return child;
}
function stop(code) {
  for (const child of children) if (child.exitCode === null) child.kill();
  process.exit(code);
}
process.on("SIGINT", () => stop(0));
process.on("SIGTERM", () => stop(0));
const guides = run("python", ["-m", "mkdocs", "serve", "--dev-addr", "127.0.0.1:8766"], root);
guides.on("exit", code => stop(code ?? 1));
const assets = run(process.execPath, ["scripts/prepare.mjs", "--watch"]);
assets.on("exit", code => stop(code ?? 1));
const next = run(process.execPath, ["node_modules/next/dist/bin/next", "dev", "--hostname", "127.0.0.1"]);
stop((await once(next, "exit"))[0] ?? 1);
