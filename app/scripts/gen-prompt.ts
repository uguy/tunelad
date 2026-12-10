// Generates server/src/main/resources/explore/prompt.txt: bun scripts/gen-prompt.ts (bun run gen:prompt)
// The library imports .svelte files, which plain bun cannot load: a Vite server in middleware mode compiles them.
import { svelte } from '@sveltejs/vite-plugin-svelte';
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { createServer } from 'vite';

const root = resolve(import.meta.dirname, '..');
const target = resolve(root, '../server/src/main/resources/explore/prompt.txt');
const sidecar = 'http://127.0.0.1:8100';

const server = await createServer({
	root,
	configFile: false,
	logLevel: 'error',
	appType: 'custom',
	server: { middlewareMode: true, hmr: false, watch: null },
	plugins: [svelte()],
	resolve: { alias: { '#lib': resolve(root, 'src/lib') } },
	ssr: { noExternal: ['@openuidev/svelte-lang', '@openuidev/lang-core'] }
});
try {
	const { systemPrompt } = await server.ssrLoadModule('/src/lib/explore/openui/prompt.ts');
	const text: string = systemPrompt();
	mkdirSync(dirname(target), { recursive: true });
	writeFileSync(target, text);
	console.log(
		`${target}: ${text.length} chars, about ${Math.round(text.length / 4)} tokens (chars/4)`
	);
	try {
		const response = await fetch(`${sidecar}/tokenize`, {
			method: 'POST',
			headers: { 'content-type': 'application/json' },
			body: JSON.stringify({ content: text }),
			signal: AbortSignal.timeout(3000)
		});
		const { tokens } = (await response.json()) as { tokens: unknown[] };
		console.log(`${tokens.length} tokens (llama.cpp /tokenize)`);
	} catch {
		console.log(`sidecar not reachable on ${sidecar}: real token count skipped`);
	}
} finally {
	await server.close();
}
