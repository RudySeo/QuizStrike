import { backendOrigin } from "../../../../../lib/backendOrigin";

export async function GET(request: Request, { params }: { params: Promise<{ matchId: string }> }) {
  const { matchId } = await params;
  if (!/^[1-9][0-9]{0,18}$/.test(matchId)) return new Response(null, { status: 404 });

  const requestHeaders = new Headers({ Accept: "text/event-stream" });
  const cookie = request.headers.get("Cookie");
  if (cookie) requestHeaders.set("Cookie", cookie);

  try {
    const upstream = await fetch(`${backendOrigin}/api/matches/${matchId}/events`, {
      headers: requestHeaders,
      cache: "no-store",
      signal: request.signal,
    });
    // Next.js의 압축 버퍼를 거치지 않도록 SSE의 응답 스트림을 그대로 전달한다.
    const headers = new Headers({ "Cache-Control": "no-cache, no-store, no-transform" });
    const contentType = upstream.headers.get("Content-Type");
    if (contentType) headers.set("Content-Type", contentType);
    return new Response(upstream.body, { status: upstream.status, headers });
  } catch (error) {
    if (!request.signal.aborted) console.error("Could not connect to the match event stream", error);
    return new Response(null, { status: 502 });
  }
}
