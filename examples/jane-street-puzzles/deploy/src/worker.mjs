import kisoWorker from '../dist/worker.js';

const MAX_BODY_BYTES = 16 * 1024;

function jsonError(status, code) {
  return new Response(JSON.stringify({ code }), {
    status,
    headers: {
      'content-type': 'application/json',
      'cache-control': 'no-store',
      'x-content-type-options': 'nosniff',
    },
  });
}

export default {
  async fetch(request, env, context) {
    const declaredLength = Number(request.headers.get('content-length') ?? 0);
    if (Number.isFinite(declaredLength) && declaredLength > MAX_BODY_BYTES) {
      return jsonError(413, 'payload-too-large');
    }
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      const body = await request.clone().arrayBuffer();
      if (body.byteLength > MAX_BODY_BYTES) return jsonError(413, 'payload-too-large');
      const path = new URL(request.url).pathname;
      if (path === '/v1/validate-grid') {
        if (!request.headers.get('content-type')?.toLowerCase().startsWith('application/json')) {
          return jsonError(415, 'content-type-must-be-json');
        }
        try {
          JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(body));
        } catch {
          return jsonError(400, 'invalid-json');
        }
      }
    }
    return kisoWorker.fetch(request, env, context);
  },
};
