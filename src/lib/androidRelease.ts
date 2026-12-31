// Generated metadata for the actual apksigner-verified release.
export const androidRelease = Object.freeze({
  enabled: false,
  version: "1.2.1",
  url: "/downloads/prangon.apk",
  filename: "Prangon-Native-Private-Test-1.2.1.apk",
  bytes: 176935,
  sha256: "73c216e42b51990f4946f8a1b583aa773b74597af5e8290c998f99664e797107",
});
const isHtml = (response: Response) => /text\/html|application\/json/.test(response.headers.get("content-type") || "");
const isZip = (bytes: Uint8Array) => bytes.length >= 4 && bytes[0] === 0x50 && bytes[1] === 0x4b && bytes[2] === 3 && bytes[3] === 4;
export const isAndroidReleaseAvailable = async (): Promise<boolean> => {
  if (!androidRelease.enabled) return false;
  try {
    const head = await fetch(androidRelease.url, { method: "HEAD", cache: "no-cache" });
    if (head.ok && !isHtml(head) && Number(head.headers.get("content-length")) === androidRelease.bytes) return true;
    if (head.status === 404 || (head.ok && isHtml(head))) return false;
    // Some static hosts omit Content-Length or reject HEAD and Range.
    const result = await fetch(androidRelease.url, { headers: { Range: "bytes=0-3" }, cache: "no-cache" });
    if (!result.ok || isHtml(result)) { await result.body?.cancel(); return false; }
    if (result.status === 206) {
      if (!result.headers.get("content-range")?.endsWith("/" + androidRelease.bytes)) { await result.body?.cancel(); return false; }
      return isZip(new Uint8Array(await result.arrayBuffer()));
    }
    // If Range was ignored, verify the complete small APK rather than hiding a legitimate download.
    const advertised = result.headers.get("content-length");
    if (advertised && Number(advertised) > androidRelease.bytes * 2) { await result.body?.cancel(); return false; }
    const buffer = await result.arrayBuffer();
    if (buffer.byteLength !== androidRelease.bytes || !isZip(new Uint8Array(buffer))) return false;
    const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", buffer));
    return Array.from(digest, b => b.toString(16).padStart(2,"0")).join("") === androidRelease.sha256;
  } catch { return false; }
};
