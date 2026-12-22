// What the screenshot run asks Docker.

/**
 * The host port in `docker port`'s output, which `ask` returns. Right after `docker run -d` it can
 * be missing or 0 for a moment: then it asks again.
 */
export async function publishedPort(ask, { tries = 50, pauseMs = 200 } = {}) {
  for (let i = 0; i < tries; i++) {
    if (i > 0) await new Promise((r) => setTimeout(r, pauseMs));
    const port = Number((await ask().catch(() => '')).split('\n')[0].split(':').pop());
    if (port > 0) return port;
  }
  throw new Error('no published port');
}
