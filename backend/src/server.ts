import "dotenv/config";
import crypto from "node:crypto";
import express, { NextFunction, Request, Response } from "express";
import cors from "cors";
import helmet from "helmet";
import { initializeApp } from "firebase-admin/app";
import { getAuth, DecodedIdToken } from "firebase-admin/auth";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { resolveFirebaseCredential } from "./firebaseCredential.js";

const app = express();
app.use(helmet());
app.use(express.json({ limit: "10mb" }));

const allowedOrigins = new Set(
  (process.env.CORS_ORIGIN || "https://ahxanai.xo.je,http://localhost:10000")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean)
);
app.use(
  cors({
    origin: (origin, callback) => {
      // Native Android OkHttpClient calls omit Origin; browser requests from allowedOrigins are permitted.
      if (!origin || allowedOrigins.has(origin)) {
        callback(null, true);
      } else {
        callback(new Error("CORS origin not allowed"));
      }
    },
  })
);

const resolvedCred = resolveFirebaseCredential(process.env);
const projectId =
  process.env.FIREBASE_PROJECT_ID ||
  resolvedCred.serviceAccountProjectId ||
  "gen-lang-client-0434181849";
const databaseId =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-ahxanail-34126569-31c8-4496-94ef-4750db00d8ad";

const firebaseApp = initializeApp({
  credential: resolvedCred.credential,
  projectId,
});
console.log(
  `Firebase Admin initialized via ${resolvedCred.source} (project: ${projectId})`
);

const auth = getAuth(firebaseApp);
const db = getFirestore(firebaseApp, databaseId);

const PAYZAPI_BASE_URL = (process.env.PAYZAPI_BASE_URL || "https://payzapi.in/api/v1").replace(
  /\/+$/,
  ""
);
const PAYZAPI_API_KEY = process.env.PAYZAPI_API_KEY || "";
const GEMINI_API_KEY = process.env.GEMINI_API_KEY || "";
const HF_TOKEN = (process.env.HF_TOKEN || "").trim();
const BOOTSTRAP_ADMIN_EMAIL = process.env.BOOTSTRAP_ADMIN_EMAIL || "ahxantalib@gmail.com";

// In-memory sliding window rate limiter per API key (RPM)
const rateBuckets = new Map<string, number[]>();
function checkRateLimit(keyId: string, limitPerMinute: number): boolean {
  const now = Date.now();
  const windowStart = now - 60_000;
  const timestamps = (rateBuckets.get(keyId) || []).filter((t) => t > windowStart);
  if (timestamps.length >= limitPerMinute) {
    rateBuckets.set(keyId, timestamps);
    return false;
  }
  timestamps.push(now);
  rateBuckets.set(keyId, timestamps);
  return true;
}

interface AuthedRequest extends Request {
  firebaseUser?: DecodedIdToken;
}

async function requireFirebaseAuth(req: AuthedRequest, res: Response, next: NextFunction) {
  const header = req.header("Authorization") || "";
  if (!header.startsWith("Bearer ")) {
    res.status(401).json({ error: "Missing Bearer Firebase ID token" });
    return;
  }
  const token = header.slice("Bearer ".length).trim();
  try {
    const decoded = await auth.verifyIdToken(token);
    req.firebaseUser = decoded;
    next();
  } catch {
    res.status(401).json({ error: "Invalid or expired Firebase ID token" });
  }
}

async function isVerifiedAdmin(uid: string, token?: DecodedIdToken): Promise<boolean> {
  if (token?.email_verified && token.email === BOOTSTRAP_ADMIN_EMAIL) {
    return true;
  }
  const adminSnap = await db.collection("admins").doc(uid).get();
  return adminSnap.exists;
}

async function requireAdmin(req: AuthedRequest, res: Response, next: NextFunction) {
  const user = req.firebaseUser;
  if (!user) {
    res.status(401).json({ error: "Authentication required" });
    return;
  }
  const ok = await isVerifiedAdmin(user.uid, user);
  if (!ok) {
    res.status(403).json({ error: "Admin privileges required" });
    return;
  }
  next();
}

function sha256Hex(raw: string): string {
  return crypto.createHash("sha256").update(raw).digest("hex");
}

app.get("/", (_req, res) => {
  res.json({
    ok: true,
    service: "ahxanai-lab-backend",
    health: "/health",
  });
});

app.get("/health", (_req, res) => {
  res.json({
    ok: true,
    service: "ahxanai-lab-backend",
    firebaseProjectId: projectId,
    firestoreDatabaseId: databaseId,
    payzapiBaseUrl: PAYZAPI_BASE_URL,
    payzapiConfigured: Boolean(PAYZAPI_API_KEY && PAYZAPI_API_KEY !== "YOUR_NEW_API_KEY"),
    upstreamAiConfigured: Boolean(GEMINI_API_KEY && GEMINI_API_KEY !== "YOUR_SERVER_GEMINI_API_KEY"),
    hfImageConfigured: Boolean(HF_TOKEN && HF_TOKEN !== "YOUR_HUGGINGFACE_TOKEN"),
    hfVideoConfigured: true,
    freeImageFallbackEnabled: true,
    streamingChatEnabled: true,
  });
});

// ============================================================================
// 1. DEVELOPER API GATEWAY (/api/v1/*)
// ============================================================================
interface ApiCallerContext {
  uid: string;
  keyId: string;
  modelId: string;
  creditCost: number;
}

async function authenticateAndReserveCredits(
  req: Request,
  requestedModel: string,
  defaultCost: number
): Promise<{ ctx?: ApiCallerContext; errorStatus?: number; errorMessage?: string }> {
  const header = req.header("Authorization") || "";
  if (!header.startsWith("Bearer ")) {
    return { errorStatus: 401, errorMessage: "Missing Authorization: Bearer YOUR_AHXANAI_API_KEY" };
  }
  const rawKey = header.slice("Bearer ".length).trim();
  if (!rawKey.startsWith("ax_") || rawKey.length < 24) {
    return { errorStatus: 401, errorMessage: "Invalid AhxanAI API key format" };
  }

  const keyHash = sha256Hex(rawKey);
  const keySnap = await db.collectionGroup("api_keys").where("keyHash", "==", keyHash).limit(1).get();
  if (keySnap.empty) {
    return { errorStatus: 401, errorMessage: "API key not recognized" };
  }

  const keyDoc = keySnap.docs[0];
  const keyData = keyDoc.data();
  if (keyData.revoked === true) {
    return { errorStatus: 403, errorMessage: "API key has been revoked" };
  }

  const uid = String(keyData.userId);
  const modelSnap = await db.collection("ai_models").doc(requestedModel).get();
  const modelData = modelSnap.exists ? modelSnap.data() : undefined;
  if (modelData && modelData.enabled === false) {
    return { errorStatus: 403, errorMessage: `Model '${requestedModel}' is currently disabled` };
  }

  const rpmLimit = Number(modelData?.rateLimitRpm ?? 30);
  if (!checkRateLimit(keyDoc.id, rpmLimit)) {
    return { errorStatus: 429, errorMessage: "Rate limit exceeded. Retry after 60 seconds." };
  }

  const creditCost = Number(modelData?.creditCost ?? defaultCost);
  const userRef = db.collection("users").doc(uid);

  const txResult = await db.runTransaction(async (tx) => {
    const userSnap = await tx.get(userRef);
    if (!userSnap.exists) {
      return { status: 404, msg: "User account not found" };
    }
    const user = userSnap.data()!;
    if (user.suspended === true) {
      return { status: 403, msg: "Account suspended" };
    }
    const used = Number(user.apiRequestsUsed ?? 0);
    const limit = Number(user.apiRequestsLimit ?? 100);
    if (used >= limit) {
      return { status: 429, msg: "Monthly API request quota exhausted" };
    }
    const credits = Number(user.creditsBalance ?? 0);
    if (credits < creditCost) {
      return { status: 402, msg: "Insufficient credits for this request" };
    }

    tx.update(userRef, {
      creditsBalance: credits - creditCost,
      apiRequestsUsed: used + 1,
      updatedAt: FieldValue.serverTimestamp(),
    });
    tx.update(keyDoc.ref, {
      requestsCount: FieldValue.increment(1),
      lastUsedAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { status: 200, msg: "ok" };
  });

  if (txResult.status !== 200) {
    return { errorStatus: txResult.status, errorMessage: txResult.msg };
  }

  return {
    ctx: {
      uid,
      keyId: keyDoc.id,
      modelId: requestedModel,
      creditCost,
    },
  };
}

async function recordApiLog(
  ctx: ApiCallerContext,
  endpoint: string,
  statusCode: number,
  startedAt: number
) {
  await db
    .collection("users")
    .doc(ctx.uid)
    .collection("api_logs")
    .add({
      userId: ctx.uid,
      keyId: ctx.keyId,
      endpoint,
      modelId: ctx.modelId,
      statusCode,
      success: statusCode >= 200 && statusCode < 300,
      creditsCharged: statusCode >= 200 && statusCode < 300 ? ctx.creditCost : 0,
      latencyMs: Date.now() - startedAt,
      createdAt: FieldValue.serverTimestamp(),
    });
}

const TEXT_FALLBACK_MODELS = [
  "gemini-2.5-flash",
  "gemini-2.5-flash-lite",
  "gemini-3.5-flash-lite",
];

const IMAGE_FALLBACK_MODELS = [
  "gemini-2.5-flash-image",
  "gemini-3.1-flash-image-preview",
  "gemini-2.5-flash-image-preview",
  "gemini-2.0-flash-preview-image-generation",
  "gemini-nano-banana-2.1",
];

const IMAGEN_FALLBACK_MODELS = [
  "imagen-4.0-generate-001",
  "imagen-3.0-generate-002",
];

const resolvedModelCache = new Map<string, string>();
let cachedAvailableImageModels: { expiresAt: number; models: string[] } | null = null;
let geminiImageBlockedUntil = 0;

// Short-lived user suspension cache (60s) to eliminate repeat Firestore lookups on fast chat turns
const userStatusCache = new Map<string, { suspended: boolean; expiresAt: number }>();
async function isUserSuspendedFast(uid: string): Promise<boolean> {
  const cached = userStatusCache.get(uid);
  if (cached && cached.expiresAt > Date.now()) {
    return cached.suspended;
  }
  const snap = await db.collection("users").doc(uid).get();
  const suspended = snap.exists && snap.data()?.suspended === true;
  userStatusCache.set(uid, { suspended, expiresAt: Date.now() + 60_000 });
  return suspended;
}

async function callUpstreamGemini(modelId: string, payload: unknown): Promise<globalThis.Response> {
  if (!GEMINI_API_KEY || GEMINI_API_KEY === "YOUR_SERVER_GEMINI_API_KEY") {
    throw new Error("Server GEMINI_API_KEY is not configured.");
  }
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
    modelId
  )}:generateContent?key=${encodeURIComponent(GEMINI_API_KEY)}`;
  return fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
}

async function discoverImageModelsFromApi(): Promise<string[]> {
  if (!GEMINI_API_KEY || GEMINI_API_KEY === "YOUR_SERVER_GEMINI_API_KEY") return [];
  if (cachedAvailableImageModels && cachedAvailableImageModels.expiresAt > Date.now()) {
    return cachedAvailableImageModels.models;
  }
  try {
    const res = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models?key=${encodeURIComponent(GEMINI_API_KEY)}`
    );
    if (!res.ok) return [];
    const body = (await res.json()) as {
      models?: Array<{ name?: string; supportedGenerationMethods?: string[] }>;
    };
    const found = (body.models || [])
      .map((m) => String(m.name || "").replace(/^models\//, ""))
      .filter((name) => /image|imagen/i.test(name));
    cachedAvailableImageModels = {
      expiresAt: Date.now() + 10 * 60 * 1000,
      models: found,
    };
    return found;
  } catch {
    return [];
  }
}

async function callUpstreamGeminiWithFallback(
  requestedModel: string,
  fallbackList: string[],
  payload: unknown
): Promise<{ upstream: globalThis.Response; data: any; usedModel: string }> {
  const cachedModel = resolvedModelCache.get(requestedModel);
  const candidates = Array.from(
    new Set([cachedModel, requestedModel, ...fallbackList].filter((m): m is string => Boolean(m)))
  );
  let lastUpstream: globalThis.Response | null = null;
  let lastData: any = {};
  let lastModel = candidates[0] || requestedModel;
  let bestErrorStatus = 0;
  let bestErrorData: any = null;

  for (const candidate of candidates) {
    const upstream = await callUpstreamGemini(candidate, payload);
    const data = await upstream.json().catch(() => ({}));
    lastUpstream = upstream;
    lastData = data;
    lastModel = candidate;
    if (upstream.ok) {
      resolvedModelCache.set(requestedModel, candidate);
      return { upstream, data, usedModel: candidate };
    }
    if (upstream.status !== 404 && !bestErrorStatus) {
      bestErrorStatus = upstream.status;
      bestErrorData = data;
    }
    if (![400, 404, 429, 503].includes(upstream.status)) {
      break;
    }
  }
  if (bestErrorStatus && lastUpstream?.status === 404) {
    return {
      upstream: { ok: false, status: bestErrorStatus } as globalThis.Response,
      data: bestErrorData,
      usedModel: lastModel,
    };
  }
  return { upstream: lastUpstream!, data: lastData, usedModel: lastModel };
}

app.post("/api/v1/chat/completions", async (req, res) => {
  const startedAt = Date.now();
  const model = typeof req.body?.model === "string" ? req.body.model : "gemini-4-hydrogen";
  const messages = Array.isArray(req.body?.messages) ? req.body.messages : [];
  if (messages.length === 0) {
    res.status(400).json({ error: "messages array is required" });
    return;
  }

  const gate = await authenticateAndReserveCredits(req, model, 2);
  if (!gate.ctx) {
    res.status(gate.errorStatus || 401).json({ error: gate.errorMessage });
    return;
  }

  try {
    const contents = messages.map((m: { role?: string; content?: string }) => ({
      role: m.role === "assistant" || m.role === "model" ? "model" : "user",
      parts: [{ text: String(m.content || "") }],
    }));
    const { upstream, data, usedModel } = await callUpstreamGeminiWithFallback(
      model,
      TEXT_FALLBACK_MODELS,
      { contents }
    );
    if (!upstream.ok) {
      await recordApiLog(gate.ctx, "/api/v1/chat/completions", upstream.status, startedAt);
      res.status(upstream.status).json({ error: data.error?.message || "Upstream model error" });
      return;
    }

    const replyText =
      (data.candidates as Array<{ content?: { parts?: Array<{ text?: string }> } }> | undefined)
        ?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "";
    await recordApiLog(gate.ctx, "/api/v1/chat/completions", 200, startedAt);
    res.json({
      id: `chatcmpl_${crypto.randomUUID()}`,
      object: "chat.completion",
      model: usedModel,
      choices: [
        {
          index: 0,
          message: { role: "assistant", content: replyText },
          finish_reason: "stop",
        },
      ],
      usage: { credits_charged: gate.ctx.creditCost },
    });
  } catch (err) {
    await recordApiLog(gate.ctx, "/api/v1/chat/completions", 502, startedAt);
    res.status(502).json({ error: err instanceof Error ? err.message : "Gateway error" });
  }
});

async function prepareVisualPrompt(
  prompt: string,
  mode: "image" | "video",
  imageBase64?: string,
  imageMimeType?: string
): Promise<string> {
  if (!GEMINI_API_KEY || GEMINI_API_KEY === "YOUR_SERVER_GEMINI_API_KEY") {
    return prompt;
  }
  try {
    const parts: Array<Record<string, unknown>> = [];
    if (imageBase64) {
      parts.push({ inlineData: { mimeType: imageMimeType || "image/jpeg", data: imageBase64 } });
      parts.push({
        text: `Analyze this reference image and combine its subject, colors, and style with the user's ${mode} request (translate Hinglish/Hindi/Urdu to clear English if needed): "${prompt}". Return ONLY one vivid, concise English ${mode}-generation prompt (max 70 words). No quotes or commentary.`,
      });
    } else {
      parts.push({
        text: `Convert this user ${mode} request (which may be in Hinglish, Hindi, Urdu, or short English) into one clear, accurate English ${mode}-generation prompt. Preserve any requested text/names literally (e.g. "hii ka image banao" -> bold stylish 3D typography artwork of the word "HII"). Add cinematic lighting & detail without inventing unrelated people or subjects. Request: "${prompt}". Return ONLY the English prompt (max 60 words).`,
      });
    }

    const { upstream, data } = await callUpstreamGeminiWithFallback(
      "gemini-2.5-flash-lite",
      TEXT_FALLBACK_MODELS,
      {
        contents: [{ role: "user", parts }],
        generationConfig: { thinkingConfig: { thinkingBudget: 0 } },
      }
    );
    if (upstream.ok) {
      const enriched =
        (data.candidates as Array<{ content?: { parts?: Array<{ text?: string }> } }> | undefined)
          ?.[0]?.content?.parts?.map((p) => p.text || "").join("").trim() || "";
      if (enriched) {
        return enriched.replace(/^["']|["']$/g, "").slice(0, 400);
      }
    }
  } catch {
    // Fall back to original prompt if translation/enrichment fails
  }
  return prompt;
}

function hfHeaders(json = true): Record<string, string> {
  const headers: Record<string, string> = {};
  if (json) headers["Content-Type"] = "application/json";
  if (HF_TOKEN && HF_TOKEN !== "YOUR_HUGGINGFACE_TOKEN") {
    headers["Authorization"] = `Bearer ${HF_TOKEN}`;
  }
  return headers;
}

async function callGradioSpace(
  host: string,
  endpoint: string,
  data: unknown[],
  timeoutMs: number
): Promise<unknown[]> {
  const postRes = await fetch(`${host}/gradio_api/call/${endpoint}`, {
    method: "POST",
    headers: hfHeaders(true),
    body: JSON.stringify({ data }),
    signal: AbortSignal.timeout(25_000),
  });
  const postText = await postRes.text();
  if (!postRes.ok) {
    throw new Error(`Hugging Face Space POST HTTP ${postRes.status}`);
  }
  const postJson = JSON.parse(postText) as { event_id?: string };
  if (!postJson.event_id) {
    throw new Error("Hugging Face Space did not return event_id");
  }

  const sseRes = await fetch(`${host}/gradio_api/call/${endpoint}/${postJson.event_id}`, {
    headers: hfHeaders(false),
    signal: AbortSignal.timeout(timeoutMs),
  });
  const sseText = await sseRes.text();
  if (!sseRes.ok) {
    throw new Error(`Hugging Face Space stream HTTP ${sseRes.status}`);
  }

  const blocks = sseText.split(/\r?\n\r?\n/);
  for (const block of blocks) {
    const eventMatch = block.match(/^event:\s*(.+)$/m);
    const dataMatch = block.match(/^data:\s*(.+)$/m);
    const eventType = eventMatch?.[1]?.trim();
    const rawData = dataMatch?.[1]?.trim();
    if (eventType === "error") {
      throw new Error(rawData || "Hugging Face Space generation failed");
    }
    if (eventType === "complete" && rawData) {
      return JSON.parse(rawData) as unknown[];
    }
  }
  throw new Error("Hugging Face Space completed without output data");
}

async function generateViaHuggingFaceImage(
  prompt: string
): Promise<{ model: string; b64_json: string; mime_type: string } | null> {
  const spaces = [
    {
      model: "hf/FLUX.1-schnell",
      host: "https://black-forest-labs-flux-1-schnell.hf.space",
      endpoint: "infer",
      payload: [prompt, 0, true, 768, 768, 4],
    },
    {
      model: "hf/FLUX.1-schnell-alt",
      host: "https://evalstate-flux1-schnell.hf.space",
      endpoint: "infer",
      payload: [prompt, 0, true, 768, 768, 4],
    },
  ];

  for (const sp of spaces) {
    try {
      const result = await callGradioSpace(sp.host, sp.endpoint, sp.payload, 75_000);
      const first = result[0] as { url?: string; path?: string } | undefined;
      const fileUrl =
        first?.url || (first?.path ? `${sp.host}/gradio_api/file=${first.path}` : "");
      if (!fileUrl) continue;

      const fileRes = await fetch(fileUrl, {
        headers: hfHeaders(false),
        signal: AbortSignal.timeout(30_000),
      });
      if (!fileRes.ok) continue;
      const buf = Buffer.from(await fileRes.arrayBuffer());
      if (buf.length > 1000) {
        const ct = (fileRes.headers.get("content-type") || "").toLowerCase();
        return {
          model: sp.model,
          b64_json: buf.toString("base64"),
          mime_type: ct.startsWith("image/") ? ct.split(";")[0] : "image/webp",
        };
      }
    } catch {
      // Try next HF Space or Pollinations fallback
    }
  }
  return null;
}

async function generateViaHuggingFaceVideo(params: {
  prompt: string;
  imageBase64?: string;
  imageMimeType?: string;
}): Promise<{ model: string; b64_json: string; mime_type: string }> {
  const finalPrompt = await prepareVisualPrompt(
    params.prompt,
    "video",
    params.imageBase64,
    params.imageMimeType
  );
  const negPrompt = "worst quality, inconsistent motion, blurry, jittery, distorted";
  const videoSpaces = [
    {
      model: "hf/LTX-Video-Distilled",
      host: "https://lightricks-ltx-video-distilled.hf.space",
      endpoint: "text_to_video",
      payload: [finalPrompt, negPrompt, null, null, 512, 704, "text-to-video", 2, 9, 42, true, 1, true],
    },
    {
      model: "hf/LTX-Video-ZeroGPU",
      host: "https://deeprat-ltx-video-zerogpu-optimized.hf.space",
      endpoint: "text_to_video",
      payload: [finalPrompt, negPrompt, null, null, 512, 704, "text-to-video", 2, 9, 42, true, 1, true, false],
    },
  ];

  let lastErr = "Hugging Face AI Video servers are busy. Please retry in a moment.";
  for (const sp of videoSpaces) {
    try {
      const result = await callGradioSpace(sp.host, sp.endpoint, sp.payload, 110_000);
      const first = result[0] as
        | { video?: { url?: string; path?: string }; url?: string; path?: string }
        | undefined;
      const fileUrl =
        first?.video?.url ||
        first?.url ||
        (first?.video?.path ? `${sp.host}/gradio_api/file=${first.video.path}` : "");
      if (!fileUrl) continue;

      const fileRes = await fetch(fileUrl, {
        headers: hfHeaders(false),
        signal: AbortSignal.timeout(45_000),
      });
      if (!fileRes.ok) {
        lastErr = `Video download failed (HTTP ${fileRes.status})`;
        continue;
      }
      const buf = Buffer.from(await fileRes.arrayBuffer());
      if (buf.length > 5000) {
        const ct = (fileRes.headers.get("content-type") || "").toLowerCase();
        return {
          model: sp.model,
          b64_json: buf.toString("base64"),
          mime_type: ct.startsWith("video/") ? ct.split(";")[0] : "video/mp4",
        };
      }
    } catch (err) {
      lastErr = err instanceof Error ? err.message : lastErr;
    }
  }
  throw new Error(lastErr);
}

async function generateViaPollinations(
  prompt: string
): Promise<{ model: string; b64_json: string; mime_type: string }> {
  const cleanPrompt = prompt.replace(/\s+/g, " ").trim().slice(0, 380);
  const attempts = [
    { width: 768, height: 768, seed: Math.floor(Math.random() * 1_000_000) },
    { width: 512, height: 512, seed: Math.floor(Math.random() * 1_000_000) },
  ];
  let lastError = "Free image service is temporarily busy.";

  for (const cfg of attempts) {
    try {
      const url = `https://image.pollinations.ai/prompt/${encodeURIComponent(cleanPrompt)}?width=${cfg.width}&height=${cfg.height}&model=flux&nologo=true&seed=${cfg.seed}`;
      const res = await fetch(url, {
        headers: {
          "User-Agent": "AhxanAI-Lab-Backend/1.0",
          Accept: "image/*",
        },
        signal: AbortSignal.timeout(45_000),
      });
      const contentType = (res.headers.get("content-type") || "").toLowerCase();
      if (res.ok && contentType.startsWith("image/")) {
        const buf = Buffer.from(await res.arrayBuffer());
        if (buf.length > 1000) {
          return {
            model: "pollinations-flux",
            b64_json: buf.toString("base64"),
            mime_type: contentType.split(";")[0] || "image/jpeg",
          };
        }
      }
      lastError = `Free image provider unavailable (HTTP ${res.status})`;
    } catch (err) {
      lastError = err instanceof Error ? err.message : "Free image generation timed out";
    }
  }
  throw new Error(lastError);
}

async function generateImageWithProviders(params: {
  prompt: string;
  requestedModel?: string;
  imageBase64?: string;
  imageMimeType?: string;
}): Promise<{ model: string; b64_json: string; mime_type: string }> {
  const { prompt, requestedModel, imageBase64, imageMimeType } = params;
  const geminiConfigured = Boolean(GEMINI_API_KEY && GEMINI_API_KEY !== "YOUR_SERVER_GEMINI_API_KEY");

  if (geminiConfigured && Date.now() > geminiImageBlockedUntil) {
    const parts: Array<Record<string, unknown>> = [];
    if (imageBase64) {
      parts.push({ inlineData: { mimeType: imageMimeType || "image/jpeg", data: imageBase64 } });
    }
    parts.push({ text: prompt });

    const discovered = await discoverImageModelsFromApi();
    const geminiCandidates = Array.from(
      new Set([
        ...(requestedModel ? [requestedModel] : []),
        ...discovered.filter((m) => !/^imagen-/i.test(m)),
        ...IMAGE_FALLBACK_MODELS,
      ])
    );

    const { upstream, data, usedModel } = await callUpstreamGeminiWithFallback(
      geminiCandidates[0] || "gemini-2.5-flash-image",
      geminiCandidates,
      {
        contents: [{ role: "user", parts }],
        generationConfig: { responseModalities: ["IMAGE", "TEXT"] },
      }
    );

    if (upstream.ok) {
      const imagePart = (
        data.candidates as
          | Array<{ content?: { parts?: Array<{ inlineData?: { mimeType?: string; data?: string } }> } }>
          | undefined
      )?.[0]?.content?.parts?.find((p) => p.inlineData?.data);
      if (imagePart?.inlineData?.data) {
        return {
          model: usedModel,
          b64_json: imagePart.inlineData.data,
          mime_type: imagePart.inlineData.mimeType || "image/png",
        };
      }
    }

    if (!imageBase64) {
      const imagenCandidates = Array.from(
        new Set([...discovered.filter((m) => /^imagen-/i.test(m)), ...IMAGEN_FALLBACK_MODELS])
      );
      for (const imgModel of imagenCandidates) {
        const predictRes = await fetch(
          `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
            imgModel
          )}:predict?key=${encodeURIComponent(GEMINI_API_KEY)}`,
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              instances: [{ prompt }],
              parameters: { sampleCount: 1 },
            }),
          }
        );
        const predictData = (await predictRes.json().catch(() => ({}))) as {
          predictions?: Array<{ bytesBase64Encoded?: string; mimeType?: string }>;
        };
        if (predictRes.ok && predictData.predictions?.[0]?.bytesBase64Encoded) {
          return {
            model: imgModel,
            b64_json: predictData.predictions[0].bytesBase64Encoded,
            mime_type: predictData.predictions[0].mimeType || "image/png",
          };
        }
      }
    }

    // Cache Google image block for 30 minutes so subsequent requests skip doomed retries
    geminiImageBlockedUntil = Date.now() + 30 * 60 * 1000;
  }

  const finalPrompt = await prepareVisualPrompt(prompt, "image", imageBase64, imageMimeType);
  const hfResult = await generateViaHuggingFaceImage(finalPrompt);
  if (hfResult) {
    return hfResult;
  }
  return generateViaPollinations(finalPrompt);
}

app.post("/api/v1/images/generations", async (req, res) => {
  const startedAt = Date.now();
  const model = typeof req.body?.model === "string" ? req.body.model : "gemini-nano-banana-2.1";
  const prompt = typeof req.body?.prompt === "string" ? req.body.prompt.trim() : "";
  if (!prompt) {
    res.status(400).json({ error: "prompt is required" });
    return;
  }

  const gate = await authenticateAndReserveCredits(req, model, 8);
  if (!gate.ctx) {
    res.status(gate.errorStatus || 401).json({ error: gate.errorMessage });
    return;
  }

  try {
    const generated = await generateImageWithProviders({
      prompt,
      requestedModel: model,
    });
    await recordApiLog(gate.ctx, "/api/v1/images/generations", 200, startedAt);
    res.json({
      created: Math.floor(Date.now() / 1000),
      model: generated.model,
      data: [{ b64_json: generated.b64_json, mime_type: generated.mime_type }],
      usage: { credits_charged: gate.ctx.creditCost },
    });
  } catch (err) {
    await recordApiLog(gate.ctx, "/api/v1/images/generations", 502, startedAt);
    res.status(502).json({ error: err instanceof Error ? err.message : "Gateway error" });
  }
});

app.post("/api/v1/audio/speech", async (req, res) => {
  const startedAt = Date.now();
  const model = typeof req.body?.model === "string" ? req.body.model : "gemini-3.1-flash-tts-preview";
  const input = typeof req.body?.input === "string" ? req.body.input.trim() : "";
  if (!input) {
    res.status(400).json({ error: "input text is required" });
    return;
  }

  const gate = await authenticateAndReserveCredits(req, model, 3);
  if (!gate.ctx) {
    res.status(gate.errorStatus || 401).json({ error: gate.errorMessage });
    return;
  }

  try {
    const upstream = await callUpstreamGemini(model, {
      contents: [{ role: "user", parts: [{ text: input }] }],
      generationConfig: { responseModalities: ["AUDIO"] },
    });
    const data = (await upstream.json()) as {
      candidates?: Array<{
        content?: { parts?: Array<{ inlineData?: { mimeType?: string; data?: string } }> };
      }>;
      error?: { message?: string };
    };
    if (!upstream.ok) {
      await recordApiLog(gate.ctx, "/api/v1/audio/speech", upstream.status, startedAt);
      res.status(upstream.status).json({ error: data.error?.message || "Upstream audio error" });
      return;
    }
    const audioPart = data.candidates?.[0]?.content?.parts?.find((p) => p.inlineData?.data);
    await recordApiLog(gate.ctx, "/api/v1/audio/speech", 200, startedAt);
    res.json({
      model,
      audio_base64: audioPart?.inlineData?.data || "",
      mime_type: audioPart?.inlineData?.mimeType || "audio/wav",
      usage: { credits_charged: gate.ctx.creditCost },
    });
  } catch (err) {
    await recordApiLog(gate.ctx, "/api/v1/audio/speech", 502, startedAt);
    res.status(502).json({ error: err instanceof Error ? err.message : "Gateway error" });
  }
});

app.post("/api/v1/audio/transcriptions", async (req, res) => {
  const startedAt = Date.now();
  const model = typeof req.body?.model === "string" ? req.body.model : "gemini-4-hydrogen";
  const audioBase64 = typeof req.body?.audio_base64 === "string" ? req.body.audio_base64 : "";
  const mimeType = typeof req.body?.mime_type === "string" ? req.body.mime_type : "audio/mp3";
  if (!audioBase64) {
    res.status(400).json({ error: "audio_base64 is required" });
    return;
  }

  const gate = await authenticateAndReserveCredits(req, model, 3);
  if (!gate.ctx) {
    res.status(gate.errorStatus || 401).json({ error: gate.errorMessage });
    return;
  }

  try {
    const upstream = await callUpstreamGemini(model, {
      contents: [
        {
          role: "user",
          parts: [
            { inlineData: { mimeType, data: audioBase64 } },
            { text: "Transcribe this audio accurately and return plain text." },
          ],
        },
      ],
    });
    const data = (await upstream.json()) as {
      candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
      error?: { message?: string };
    };
    if (!upstream.ok) {
      await recordApiLog(gate.ctx, "/api/v1/audio/transcriptions", upstream.status, startedAt);
      res.status(upstream.status).json({ error: data.error?.message || "Upstream transcription error" });
      return;
    }
    const transcript =
      data.candidates?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "";
    await recordApiLog(gate.ctx, "/api/v1/audio/transcriptions", 200, startedAt);
    res.json({ text: transcript, model, usage: { credits_charged: gate.ctx.creditCost } });
  } catch (err) {
    await recordApiLog(gate.ctx, "/api/v1/audio/transcriptions", 502, startedAt);
    res.status(502).json({ error: err instanceof Error ? err.message : "Gateway error" });
  }
});

// ============================================================================
// 1B. AUTHENTICATED IN-APP AI GATEWAY (/api/app/*)
//     Used as fallback when Firebase App Check rejects sideloaded APK builds.
// ============================================================================
function buildGeminiGeneratePayload(req: Request): {
  model: string;
  fastPayload: Record<string, unknown>;
  plainPayload: Record<string, unknown>;
  error?: string;
} {
  const model =
    typeof req.body?.model === "string" && req.body.model.trim()
      ? req.body.model.trim()
      : "gemini-2.5-flash";
  const systemInstruction =
    typeof req.body?.systemInstruction === "string" ? req.body.systemInstruction.trim() : "";
  const prompt = typeof req.body?.prompt === "string" ? req.body.prompt.trim() : "";
  const imageBase64 = typeof req.body?.imageBase64 === "string" ? req.body.imageBase64.trim() : "";
  const imageMimeType =
    typeof req.body?.imageMimeType === "string" && req.body.imageMimeType.trim()
      ? req.body.imageMimeType.trim()
      : "image/jpeg";
  const rawHistory = Array.isArray(req.body?.history) ? req.body.history : [];

  if (!prompt && !imageBase64) {
    return { model, fastPayload: {}, plainPayload: {}, error: "prompt or imageBase64 is required" };
  }

  const contents: Array<{ role: string; parts: Array<Record<string, unknown>> }> = [];
  for (const item of rawHistory) {
    const text = typeof item?.text === "string" ? item.text.trim() : "";
    if (!text) continue;
    const role = item?.role === "model" || item?.role === "assistant" ? "model" : "user";
    const last = contents[contents.length - 1];
    if (last && last.role === role) {
      const firstPart = last.parts[0] as { text?: string };
      firstPart.text = `${firstPart.text || ""}\n${text}`;
    } else {
      contents.push({ role, parts: [{ text }] });
    }
  }
  while (contents.length > 0 && contents[0].role !== "user") {
    contents.shift();
  }
  while (contents.length > 0 && contents[contents.length - 1].role !== "model") {
    contents.pop();
  }

  const turnParts: Array<Record<string, unknown>> = [];
  if (imageBase64) {
    turnParts.push({ inlineData: { mimeType: imageMimeType, data: imageBase64 } });
  }
  turnParts.push({ text: prompt || "Analyze the attached image." });
  contents.push({ role: "user", parts: turnParts });

  const fastPayload: Record<string, unknown> = {
    contents,
    generationConfig: {
      thinkingConfig: { thinkingBudget: 0 },
    },
  };
  const plainPayload: Record<string, unknown> = { contents };
  if (systemInstruction) {
    fastPayload.systemInstruction = { parts: [{ text: systemInstruction }] };
    plainPayload.systemInstruction = { parts: [{ text: systemInstruction }] };
  }
  return { model, fastPayload, plainPayload };
}

app.post("/api/app/generate/stream", requireFirebaseAuth, async (req: AuthedRequest, res) => {
  const uid = req.firebaseUser!.uid;
  if (await isUserSuspendedFast(uid)) {
    res.status(403).json({ error: "Account suspended" });
    return;
  }
  const built = buildGeminiGeneratePayload(req);
  if (built.error) {
    res.status(400).json({ error: built.error });
    return;
  }
  if (!GEMINI_API_KEY || GEMINI_API_KEY === "YOUR_SERVER_GEMINI_API_KEY") {
    res.status(503).json({ error: "Server GEMINI_API_KEY is not configured." });
    return;
  }

  const cachedModel = resolvedModelCache.get(built.model);
  const candidates = Array.from(
    new Set([cachedModel, built.model, ...TEXT_FALLBACK_MODELS].filter((m): m is string => Boolean(m)))
  );

  let selectedUpstream: globalThis.Response | null = null;
  let usedModel = candidates[0] || "gemini-2.5-flash";
  let lastErrorMsg = "Upstream Gemini streaming error";
  let lastStatus = 502;

  for (const candidate of candidates) {
    const payloads = [built.fastPayload, built.plainPayload];
    for (let i = 0; i < payloads.length; i += 1) {
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        candidate
      )}:streamGenerateContent?alt=sse&key=${encodeURIComponent(GEMINI_API_KEY)}`;
      const upstream = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payloads[i]),
      });
      if (upstream.ok && upstream.body) {
        selectedUpstream = upstream;
        usedModel = candidate;
        resolvedModelCache.set(built.model, candidate);
        break;
      }
      const errBody = (await upstream.json().catch(() => ({}))) as { error?: { message?: string } };
      lastStatus = upstream.status === 404 ? 502 : upstream.status;
      if (errBody?.error?.message) lastErrorMsg = errBody.error.message;
      if (upstream.status !== 400) break; // Only retry plainPayload on 400
    }
    if (selectedUpstream) break;
  }

  if (!selectedUpstream || !selectedUpstream.body) {
    res.status(lastStatus).json({ error: lastErrorMsg });
    return;
  }

  res.setHeader("Content-Type", "text/event-stream; charset=utf-8");
  res.setHeader("Cache-Control", "no-cache, no-transform");
  res.setHeader("Connection", "keep-alive");
  res.flushHeaders?.();

  const reader = selectedUpstream.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";

  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split(/\r?\n/);
      buffer = lines.pop() || "";

      for (const line of lines) {
        if (!line.startsWith("data:")) continue;
        const jsonStr = line.slice(5).trim();
        if (!jsonStr || jsonStr === "[DONE]") continue;
        try {
          const parsed = JSON.parse(jsonStr) as {
            candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
          };
          const delta = parsed.candidates?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "";
          if (delta) {
            res.write(`data: ${JSON.stringify({ delta, model: usedModel })}\n\n`);
          }
        } catch {
          // Ignore partial/keepalive frames
        }
      }
    }
    res.write(`data: ${JSON.stringify({ done: true, model: usedModel })}\n\n`);
    res.end();
  } catch (err) {
    const msg = err instanceof Error ? err.message : "Stream interrupted";
    res.write(`data: ${JSON.stringify({ error: msg })}\n\n`);
    res.end();
  }
});

app.post("/api/app/generate", requireFirebaseAuth, async (req: AuthedRequest, res) => {
  const uid = req.firebaseUser!.uid;
  if (await isUserSuspendedFast(uid)) {
    res.status(403).json({ error: "Account suspended" });
    return;
  }

  const built = buildGeminiGeneratePayload(req);
  if (built.error) {
    res.status(400).json({ error: built.error });
    return;
  }

  try {
    let { upstream, data, usedModel } = await callUpstreamGeminiWithFallback(
      built.model,
      TEXT_FALLBACK_MODELS,
      built.fastPayload
    );
    if (!upstream.ok && upstream.status === 400) {
      ({ upstream, data, usedModel } = await callUpstreamGeminiWithFallback(
        built.model,
        TEXT_FALLBACK_MODELS,
        built.plainPayload
      ));
    }
    if (!upstream.ok) {
      const safeStatus = upstream.status === 404 ? 502 : upstream.status;
      res.status(safeStatus).json({ error: data?.error?.message || "Upstream Gemini error" });
      return;
    }
    const text =
      (data.candidates as Array<{ content?: { parts?: Array<{ text?: string }> } }> | undefined)
        ?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "";
    res.json({ ok: true, model: usedModel, text });
  } catch (err) {
    res.status(502).json({ error: err instanceof Error ? err.message : "AI gateway error" });
  }
});

app.post("/api/app/image", requireFirebaseAuth, async (req: AuthedRequest, res) => {
  const uid = req.firebaseUser!.uid;
  if (await isUserSuspendedFast(uid)) {
    res.status(403).json({ error: "Account suspended" });
    return;
  }

  const prompt = typeof req.body?.prompt === "string" ? req.body.prompt.trim() : "";
  const imageBase64 = typeof req.body?.imageBase64 === "string" ? req.body.imageBase64.trim() : "";
  const imageMimeType =
    typeof req.body?.imageMimeType === "string" && req.body.imageMimeType.trim()
      ? req.body.imageMimeType.trim()
      : "image/jpeg";

  if (!prompt) {
    res.status(400).json({ error: "prompt is required" });
    return;
  }

  try {
    const generated = await generateImageWithProviders({
      prompt,
      imageBase64: imageBase64 || undefined,
      imageMimeType,
    });
    res.json({
      ok: true,
      model: generated.model,
      b64_json: generated.b64_json,
      mime_type: generated.mime_type,
    });
  } catch (err) {
    res.status(502).json({ error: err instanceof Error ? err.message : "Image gateway error" });
  }
});

const DEFAULT_VIDEO_LIMITS: Record<string, number> = {
  free: 5,
  starter: 25,
  creator: 100,
  pro: 300,
  ultra: 1000,
  enterprise: 5000,
};

app.post("/api/app/video", requireFirebaseAuth, async (req: AuthedRequest, res) => {
  const uid = req.firebaseUser!.uid;
  const userRef = db.collection("users").doc(uid);
  const userSnap = await userRef.get();
  if (!userSnap.exists) {
    res.status(404).json({ error: "User profile not found" });
    return;
  }
  const userData = userSnap.data()!;
  if (userData.suspended === true) {
    res.status(403).json({ error: "Account suspended" });
    return;
  }

  const prompt = typeof req.body?.prompt === "string" ? req.body.prompt.trim() : "";
  const imageBase64 = typeof req.body?.imageBase64 === "string" ? req.body.imageBase64.trim() : "";
  const imageMimeType =
    typeof req.body?.imageMimeType === "string" && req.body.imageMimeType.trim()
      ? req.body.imageMimeType.trim()
      : "image/jpeg";
  if (!prompt && !imageBase64) {
    res.status(400).json({ error: "prompt is required" });
    return;
  }

  const planId = String(userData.planId || "free").toLowerCase();
  const plan = await resolvePlan(planId);
  const videoLimit = Number(plan?.videoLimitPerMonth ?? DEFAULT_VIDEO_LIMITS[planId] ?? 5);
  const videoUsed = Number(userData.videoGenerationsUsed ?? 0);
  const creditCost = 10;
  const currentCredits = Number(userData.creditsBalance ?? 0);

  if (videoUsed >= videoLimit) {
    res.status(403).json({
      error: `Monthly AI Video limit reached (${videoUsed}/${videoLimit} used on ${planId.toUpperCase()} plan). Upgrade your plan for more videos.`,
    });
    return;
  }
  if (currentCredits < creditCost) {
    res.status(402).json({
      error: `Insufficient credits (${currentCredits} remaining, ${creditCost} required).`,
    });
    return;
  }

  try {
    const generated = await generateViaHuggingFaceVideo({
      prompt: prompt || "Animate this scene with smooth cinematic motion",
      imageBase64: imageBase64 || undefined,
      imageMimeType,
    });

    const txResult = await db.runTransaction(async (tx) => {
      const freshSnap = await tx.get(userRef);
      const fresh = freshSnap.data() || {};
      const freshUsed = Number(fresh.videoGenerationsUsed ?? 0);
      const freshCredits = Number(fresh.creditsBalance ?? 0);
      if (freshUsed >= videoLimit) {
        throw new Error(`Monthly AI Video limit reached (${freshUsed}/${videoLimit}).`);
      }
      if (freshCredits < creditCost) {
        throw new Error(`Insufficient credits (${freshCredits} remaining).`);
      }
      const nextUsed = freshUsed + 1;
      const nextCredits = freshCredits - creditCost;
      tx.update(userRef, {
        videoGenerationsUsed: nextUsed,
        videoGenerationsLimit: videoLimit,
        creditsBalance: nextCredits,
        updatedAt: FieldValue.serverTimestamp(),
      });
      return { videoUsed: nextUsed, creditsBalance: nextCredits };
    });

    res.json({
      ok: true,
      model: generated.model,
      b64_json: generated.b64_json,
      mime_type: generated.mime_type,
      video_used: txResult.videoUsed,
      video_limit: videoLimit,
      credits_balance: txResult.creditsBalance,
    });
  } catch (err) {
    res.status(502).json({ error: err instanceof Error ? err.message : "AI Video gateway error" });
  }
});

// ============================================================================
// 2. PAYZAPI PAYMENT GATEWAY (NO WEBHOOKS — DIRECT /check & /verify)
// ============================================================================
const ALLOWED_PROVIDERS = new Set(["fampay", "paytm", "bharatpe", "binance"]);

const DEFAULT_PLANS: Record<
  string,
  {
    name: string;
    priceInr: number;
    creditsPerMonth: number;
    apiRequestsPerMonth: number;
    videoLimitPerMonth: number;
    enabled: boolean;
  }
> = {
  free: { name: "FREE", priceInr: 0, creditsPerMonth: 100, apiRequestsPerMonth: 100, videoLimitPerMonth: 5, enabled: true },
  starter: { name: "STARTER", priceInr: 99, creditsPerMonth: 1000, apiRequestsPerMonth: 1000, videoLimitPerMonth: 25, enabled: true },
  creator: { name: "CREATOR", priceInr: 299, creditsPerMonth: 5000, apiRequestsPerMonth: 5000, videoLimitPerMonth: 100, enabled: true },
  pro: { name: "PRO", priceInr: 799, creditsPerMonth: 20000, apiRequestsPerMonth: 20000, videoLimitPerMonth: 300, enabled: true },
  ultra: { name: "ULTRA", priceInr: 1499, creditsPerMonth: 50000, apiRequestsPerMonth: 50000, videoLimitPerMonth: 1000, enabled: true },
  enterprise: { name: "ENTERPRISE", priceInr: 0, creditsPerMonth: 250000, apiRequestsPerMonth: 250000, videoLimitPerMonth: 5000, enabled: true },
};

async function resolvePlan(planId: string) {
  const planSnap = await db.collection("plans").doc(planId).get();
  const fallback = DEFAULT_PLANS[planId];
  if (planSnap.exists) {
    const data = planSnap.data()!;
    return {
      ...fallback,
      ...data,
      videoLimitPerMonth: Number(
        data.videoLimitPerMonth ?? DEFAULT_VIDEO_LIMITS[planId] ?? 5
      ),
    };
  }
  return fallback || null;
}

async function activatePaidOrder(
  uid: string,
  orderRef: FirebaseFirestore.DocumentReference,
  order: FirebaseFirestore.DocumentData
) {
  await db.runTransaction(async (tx) => {
    const freshOrder = await tx.get(orderRef);
    if (!freshOrder.exists || freshOrder.data()?.status === "successful") {
      return; // Duplicate activation guard
    }
    const planId = String(order.planId);
    const plan = await resolvePlan(planId);
    const creditsToGrant = Number(plan?.creditsPerMonth ?? order.creditsToGrant ?? 0);
    const apiLimit = Number(plan?.apiRequestsPerMonth ?? 1000);
    const videoLimit = Number(plan?.videoLimitPerMonth ?? DEFAULT_VIDEO_LIMITS[planId] ?? 25);
    const expiresAt = Timestamp.fromDate(new Date(Date.now() + 30 * 24 * 60 * 60 * 1000));

    tx.update(orderRef, {
      status: "successful",
      updatedAt: FieldValue.serverTimestamp(),
    });
    tx.update(db.collection("users").doc(uid), {
      planId,
      creditsBalance: FieldValue.increment(creditsToGrant),
      monthlyCreditsLimit: creditsToGrant,
      apiRequestsLimit: apiLimit,
      apiRequestsUsed: 0,
      videoGenerationsUsed: 0,
      videoGenerationsLimit: videoLimit,
      subscriptionExpiresAt: expiresAt,
      lastCreditResetAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
  });

  await db.collection("users").doc(uid).collection("notifications").add({
    userId: uid,
    title: "Subscription Activated",
    body: `Payment verified! ${order.planName} is now active with ${order.creditsToGrant} credits.`,
    category: "subscription",
    read: false,
    createdAt: FieldValue.serverTimestamp(),
  });
}

app.post("/api/payments/create", requireFirebaseAuth, async (req: AuthedRequest, res) => {
  const uid = req.firebaseUser!.uid;
  const planId = typeof req.body?.planId === "string" ? req.body.planId.trim() : "";
  const provider =
    typeof req.body?.provider === "string" && ALLOWED_PROVIDERS.has(req.body.provider)
      ? req.body.provider
      : "fampay";

  if (!planId || planId === "free" || planId === "enterprise") {
    res.status(400).json({ error: "Select a valid paid subscription plan" });
    return;
  }
  if (!PAYZAPI_API_KEY || PAYZAPI_API_KEY === "YOUR_NEW_API_KEY") {
    res.status(503).json({ error: "PAYZAPI_API_KEY is not configured on backend" });
    return;
  }

  const plan = await resolvePlan(planId);
  if (!plan) {
    res.status(404).json({ error: "Plan not found" });
    return;
  }
  if (plan.enabled === false) {
    res.status(400).json({ error: "Selected plan is currently disabled" });
    return;
  }

  const amountInr = Number(plan.priceInr);
  const creditsToGrant = Number(plan.creditsPerMonth);
  const internalOrderId = `AX_${Date.now()}_${crypto.randomBytes(4).toString("hex")}`;

  try {
    const payzapiRes = await fetch(`${PAYZAPI_BASE_URL}/create`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-api-key": PAYZAPI_API_KEY,
      },
      body: JSON.stringify({
        amount: amountInr,
        payment_provider: provider,
        client_order_id: internalOrderId,
        customer_email: req.firebaseUser?.email || "",
        customer_name: req.firebaseUser?.name || "AhxanAI User",
        expiry_minutes: 15,
      }),
    });

    const payzapiBody = (await payzapiRes.json()) as {
      ok?: boolean;
      order_id?: string;
      amount?: number;
      payable_amount?: number;
      upi_link?: string;
      payment_url?: string;
      checkout_url?: string;
      qr_data?: string;
      expires_at?: string;
      message?: string;
      error?: string;
    };

    if (!payzapiRes.ok || payzapiBody.ok === false) {
      res
        .status(502)
        .json({ error: payzapiBody.message || payzapiBody.error || "PayZapi order creation failed" });
      return;
    }

    const payzapiOrderId = String(payzapiBody.order_id || internalOrderId);
    const payzapiOrigin = PAYZAPI_BASE_URL.replace(/\/api\/v1$/, "");
    const checkoutUrl =
      payzapiBody.payment_url ||
      payzapiBody.checkout_url ||
      `${payzapiOrigin}/pay/${encodeURIComponent(payzapiOrderId)}`;

    await db
      .collection("users")
      .doc(uid)
      .collection("orders")
      .doc(internalOrderId)
      .set({
        userId: uid,
        planId,
        planName: String(plan.name),
        amountInr,
        provider,
        payzapiOrderId,
        checkoutUrl,
        status: "pending",
        creditsToGrant,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });

    await db.collection("users").doc(uid).collection("notifications").add({
      userId: uid,
      title: "Payment Pending",
      body: `Order ${internalOrderId} for ${plan.name} (₹${amountInr}) created via ${provider}.`,
      category: "payment",
      read: false,
      createdAt: FieldValue.serverTimestamp(),
    });

    res.json({
      orderId: internalOrderId,
      payzapiOrderId,
      checkoutUrl,
      upiLink: payzapiBody.upi_link || "",
      qrData: payzapiBody.qr_data || "",
      payableAmount: Number(payzapiBody.payable_amount ?? payzapiBody.amount ?? amountInr),
      expiresAt: payzapiBody.expires_at || "",
      amountInr,
      provider,
      status: "pending",
    });
  } catch (err) {
    res.status(502).json({ error: err instanceof Error ? err.message : "PayZapi network error" });
  }
});

app.get("/api/payments/check", requireFirebaseAuth, async (req: AuthedRequest, res) => {
  const uid = req.firebaseUser!.uid;
  const orderId = typeof req.query.order_id === "string" ? req.query.order_id.trim() : "";
  if (!orderId) {
    res.status(400).json({ error: "order_id query parameter is required" });
    return;
  }
  if (!PAYZAPI_API_KEY || PAYZAPI_API_KEY === "YOUR_NEW_API_KEY") {
    res.status(503).json({ error: "PAYZAPI_API_KEY is not configured on backend" });
    return;
  }

  const orderRef = db.collection("users").doc(uid).collection("orders").doc(orderId);
  const orderSnap = await orderRef.get();
  if (!orderSnap.exists) {
    res.status(404).json({ error: "Order not found" });
    return;
  }
  const order = orderSnap.data()!;
  if (order.status === "successful") {
    res.json({
      orderId,
      payzapiOrderId: order.payzapiOrderId,
      status: "successful",
      amountInr: order.amountInr,
      planId: order.planId,
      alreadyActivated: true,
    });
    return;
  }

  try {
    const checkRes = await fetch(
      `${PAYZAPI_BASE_URL}/check?order_id=${encodeURIComponent(String(order.payzapiOrderId))}`,
      {
        headers: { "x-api-key": PAYZAPI_API_KEY },
      }
    );
    const checkBody = (await checkRes.json()) as {
      order_id?: string;
      status?: string;
      amount?: number | string;
      payable_amount?: number | string;
      message?: string;
      error?: string;
    };
    if (!checkRes.ok) {
      res
        .status(502)
        .json({ error: checkBody.message || checkBody.error || "PayZapi status check failed" });
      return;
    }

    const remoteOrderId = String(checkBody.order_id || "");
    const remoteAmount = Number(checkBody.payable_amount ?? checkBody.amount ?? 0);
    const rawStatus = String(checkBody.status || "pending").toLowerCase();

    if (remoteOrderId && remoteOrderId !== String(order.payzapiOrderId)) {
      res.status(400).json({ error: "PayZapi order_id mismatch" });
      return;
    }

    let normalizedStatus: "successful" | "pending" | "failed" | "expired" = "pending";
    if (["success", "successful", "paid", "completed", "verified"].includes(rawStatus)) {
      if (remoteAmount > 0 && remoteAmount + 1 < Number(order.amountInr)) {
        res.status(400).json({ error: "Verified payment amount is less than plan price" });
        return;
      }
      normalizedStatus = "successful";
    } else if (rawStatus === "failed") {
      normalizedStatus = "failed";
    } else if (rawStatus === "expired") {
      normalizedStatus = "expired";
    }

    if (normalizedStatus === "successful") {
      await activatePaidOrder(uid, orderRef, order);
    } else {
      await orderRef.update({
        status: normalizedStatus,
        updatedAt: FieldValue.serverTimestamp(),
      });
    }

    res.json({
      orderId,
      payzapiOrderId: order.payzapiOrderId,
      status: normalizedStatus,
      amountInr: order.amountInr,
      planId: order.planId,
    });
  } catch (err) {
    res.status(502).json({ error: err instanceof Error ? err.message : "PayZapi check error" });
  }
});

app.post("/api/payments/verify", requireFirebaseAuth, async (req: AuthedRequest, res) => {
  const uid = req.firebaseUser!.uid;
  const orderId = typeof req.body?.orderId === "string" ? req.body.orderId.trim() : "";
  const utr = typeof req.body?.utr === "string" ? req.body.utr.trim() : "";

  if (!orderId || !utr) {
    res.status(400).json({ error: "orderId and utr are required" });
    return;
  }
  if (!PAYZAPI_API_KEY || PAYZAPI_API_KEY === "YOUR_NEW_API_KEY") {
    res.status(503).json({ error: "PAYZAPI_API_KEY is not configured on backend" });
    return;
  }

  const orderRef = db.collection("users").doc(uid).collection("orders").doc(orderId);
  const orderSnap = await orderRef.get();
  if (!orderSnap.exists) {
    res.status(404).json({ error: "Order not found" });
    return;
  }
  const order = orderSnap.data()!;
  if (order.status === "successful") {
    res.json({
      orderId,
      payzapiOrderId: order.payzapiOrderId,
      status: "successful",
      amountInr: order.amountInr,
      planId: order.planId,
      alreadyActivated: true,
    });
    return;
  }

  try {
    const verifyRes = await fetch(`${PAYZAPI_BASE_URL}/verify`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-api-key": PAYZAPI_API_KEY,
      },
      body: JSON.stringify({
        order_id: String(order.payzapiOrderId),
        utr,
      }),
    });
    const verifyBody = (await verifyRes.json()) as {
      ok?: boolean;
      status?: string;
      message?: string;
      error?: string;
    };
    if (!verifyRes.ok) {
      res
        .status(502)
        .json({ error: verifyBody.message || verifyBody.error || "PayZapi UTR verification failed" });
      return;
    }

    const rawStatus = String(verifyBody.status || (verifyBody.ok ? "completed" : "pending")).toLowerCase();
    const isPaid = ["success", "successful", "paid", "completed", "verified"].includes(rawStatus);
    const normalizedStatus: "successful" | "pending" = isPaid ? "successful" : "pending";

    if (normalizedStatus === "successful") {
      await activatePaidOrder(uid, orderRef, order);
    }

    res.json({
      orderId,
      payzapiOrderId: order.payzapiOrderId,
      status: normalizedStatus,
      amountInr: order.amountInr,
      planId: order.planId,
      message: verifyBody.message || "",
    });
  } catch (err) {
    res.status(502).json({ error: err instanceof Error ? err.message : "PayZapi UTR verify error" });
  }
});

// ============================================================================
// 3. ADMIN ENDPOINTS (Server-verified admin role)
// ============================================================================
app.post("/api/admin/monthly-reset", requireFirebaseAuth, requireAdmin, async (req: AuthedRequest, res) => {
  const usersSnap = await db.collection("users").get();
  const plansSnap = await db.collection("plans").get();
  const plansMap = new Map(plansSnap.docs.map((d) => [d.id, d.data()]));

  let resetCount = 0;
  const batch = db.batch();
  for (const userDoc of usersSnap.docs) {
    const u = userDoc.data();
    const userPlanId = String(u.planId || "free").toLowerCase();
    const plan = plansMap.get(userPlanId);
    const credits = Number(plan?.creditsPerMonth ?? u.monthlyCreditsLimit ?? 100);
    const apiLimit = Number(plan?.apiRequestsPerMonth ?? u.apiRequestsLimit ?? 100);
    const videoLimit = Number(
      plan?.videoLimitPerMonth ?? DEFAULT_VIDEO_LIMITS[userPlanId] ?? 5
    );
    batch.update(userDoc.ref, {
      creditsBalance: credits,
      monthlyCreditsLimit: credits,
      apiRequestsUsed: 0,
      apiRequestsLimit: apiLimit,
      videoGenerationsUsed: 0,
      videoGenerationsLimit: videoLimit,
      lastCreditResetAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    resetCount += 1;
  }
  await batch.commit();

  await db.collection("audit_logs").add({
    adminUid: req.firebaseUser!.uid,
    adminEmail: req.firebaseUser!.email || "",
    action: "MONTHLY_CREDIT_RESET",
    targetType: "users",
    targetId: "all",
    details: `Reset monthly credits and API quotas for ${resetCount} users.`,
    createdAt: FieldValue.serverTimestamp(),
  });

  res.json({ ok: true, resetCount });
});

const parsedEnvPort = Number(process.env.PORT);
const port = Number.isInteger(parsedEnvPort) && parsedEnvPort > 0 ? parsedEnvPort : 10000;
app.listen(port, "0.0.0.0", () => {
  console.log(`AhxanAI Lab backend listening on http://0.0.0.0:${port}`);
});
