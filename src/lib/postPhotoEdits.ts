export type CropRatio = "original" | "square" | "portrait" | "wide";
export type PhotoFilter = "original" | "warm" | "cool" | "mono" | "vivid";
export interface PhotoEdits { crop: CropRatio; rotation: number; filter: PhotoFilter }
export const DEFAULT_PHOTO_EDITS: PhotoEdits = { crop: "original", rotation: 0, filter: "original" };

const ratios: Record<Exclude<CropRatio, "original">, number> = { square: 1, portrait: 4 / 5, wide: 16 / 9 };
const clamp = (n: number) => Math.max(0, Math.min(255, n));

export const renderPostPhoto = async (file: File, edits: PhotoEdits): Promise<{ file: File; preview: string }> => {
  const inputUrl = URL.createObjectURL(file);
  try {
    const image = new Image();
    image.src = inputUrl;
    await image.decode();
    if (!image.naturalWidth || !image.naturalHeight) throw new Error("Could not decode image");
    const rotation = ((edits.rotation % 360) + 360) % 360;
    const swapped = rotation === 90 || rotation === 270;
    const iw = image.naturalWidth, ih = image.naturalHeight;
    const rw = swapped ? ih : iw, rh = swapped ? iw : ih;
    const ratio = edits.crop === "original" ? rw / rh : ratios[edits.crop];
    const cropW = Math.min(rw, rh * ratio), cropH = Math.min(rh, rw / ratio);
    const scale = Math.min(1, 2048 / Math.max(cropW, cropH));
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(cropW * scale));
    canvas.height = Math.max(1, Math.round(cropH * scale));
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error("Image editing is unsupported in this browser");
    ctx.fillStyle = "#fff";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.save();
    ctx.translate(canvas.width / 2, canvas.height / 2);
    ctx.scale(scale, scale);
    ctx.rotate(rotation * Math.PI / 180);
    ctx.drawImage(image, -iw / 2, -ih / 2);
    ctx.restore();
    if (edits.filter !== "original") {
      const pixels = ctx.getImageData(0, 0, canvas.width, canvas.height);
      const data = pixels.data;
      for (let i = 0; i < data.length; i += 4) {
        const r = data[i], g = data[i + 1], b = data[i + 2];
        const luma = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        let nr = r, ng = g, nb = b;
        if (edits.filter === "mono") nr = ng = nb = luma;
        else if (edits.filter === "warm") { nr = r * 1.08 + 5; ng = g * 1.01; nb = b * .88; }
        else if (edits.filter === "cool") { nr = r * .9; ng = g * 1.01; nb = b * 1.10 + 4; }
        else if (edits.filter === "vivid") { nr = luma + (r - luma) * 1.25; ng = luma + (g - luma) * 1.25; nb = luma + (b - luma) * 1.25; }
        data[i] = clamp(nr); data[i + 1] = clamp(ng); data[i + 2] = clamp(nb);
      }
      ctx.putImageData(pixels, 0, 0);
    }
    const blob = await new Promise<Blob>((resolve, reject) =>
      canvas.toBlob(result => result ? resolve(result) : reject(new Error("Photo export failed")), "image/jpeg", .91));
    const preview = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result));
      reader.onerror = reject;
      reader.readAsDataURL(blob);
    });
    return { file: new File([blob], file.name.replace(/\.[^.]+$/, "") + "-edited.jpg", { type: "image/jpeg" }), preview };
  } finally { URL.revokeObjectURL(inputUrl); }
};
