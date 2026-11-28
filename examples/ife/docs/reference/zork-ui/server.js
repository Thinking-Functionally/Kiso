// Boot file for the Railway start command: wires the app handler (static
// files + the /presence ghosts endpoint) and listens dual-stack.
import http from "node:http";
import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { createStore } from "./server/presence.mjs";
import { createApp } from "./server/app.mjs";

const DIST = join(process.cwd(), "dist");
const PORT = process.env.PORT || 8080;

// valid room ids come from the built game data — the presence endpoint
// rejects anything not in this set
const roomIds = new Set(Object.keys(JSON.parse(await readFile(join(DIST, "rooms.json"), "utf8"))));
const presence = createStore(roomIds);
const handler = createApp({ distDir: DIST, presence });

// "::" binds dual-stack (IPv6 + IPv4) — Railway's proxy fabric reaches the
// container over IPv6, so an IPv4-only bind can 502 at the edge.
http.createServer(handler).listen(PORT, "::", () => console.log(`zork-ui serving dist/ on :${PORT}`));
