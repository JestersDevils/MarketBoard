// MarketBoard CORS proxy for Cloudflare Workers (free plan is plenty).
//
// Yahoo Finance's chart endpoint doesn't send CORS headers, so a web page can't call it directly.
// This worker fetches the Yahoo URL given in ?url= and returns it with CORS headers.
// It only forwards to Yahoo's chart API, so it can't be used as an open proxy.
//
// Deploy: Cloudflare dashboard > Workers & Pages > Create > Create Worker, paste this file, Deploy.
// Then in MarketBoard open Settings and enter:  https://<worker-name>.<your-subdomain>.workers.dev/?url=
//
// Optional: set ALLOWED_ORIGIN (Settings > Variables) to your Pages origin, e.g. https://you.github.io,
// so only your site can use the worker from a browser.

export default {
  async fetch(request, env) {
    const allowed = env.ALLOWED_ORIGIN || '*';
    const cors = {
      'Access-Control-Allow-Origin': allowed,
      'Access-Control-Allow-Methods': 'GET, OPTIONS',
      'Access-Control-Allow-Headers': '*',
      Vary: 'Origin',
    };
    if (request.method === 'OPTIONS') return new Response(null, { headers: cors });
    if (request.method !== 'GET') return new Response('Method not allowed', { status: 405, headers: cors });

    let target;
    try {
      target = new URL(new URL(request.url).searchParams.get('url'));
    } catch {
      return new Response('Missing or bad ?url=', { status: 400, headers: cors });
    }
    if (!/^query[12]\.finance\.yahoo\.com$/.test(target.hostname) || !target.pathname.startsWith('/v8/finance/chart/')) {
      return new Response('Only Yahoo Finance chart URLs are allowed', { status: 403, headers: cors });
    }

    const upstream = await fetch(target.toString(), {
      headers: { 'User-Agent': 'Mozilla/5.0 (compatible; MarketBoard/1.0)', Accept: 'application/json' },
    });
    const headers = new Headers(cors);
    headers.set('Content-Type', upstream.headers.get('Content-Type') || 'application/json');
    headers.set('Cache-Control', 'no-store');
    return new Response(upstream.body, { status: upstream.status, headers });
  },
};
