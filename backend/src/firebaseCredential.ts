import fs from "node:fs";
import { applicationDefault, cert, Credential, ServiceAccount } from "firebase-admin/app";

type JsonRecord = Record<string, unknown>;

function isPlainRecord(value: unknown): value is JsonRecord {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function nonEmptyString(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : null;
}

/**
 * Escapes raw unescaped newline/carriage-return/tab characters that appear inside
 * JSON string literals (common when multiline service account JSON is pasted into
 * web environment-variable editors).
 */
function escapeControlCharsInsideJsonStrings(input: string): string {
  let out = "";
  let inString = false;
  let escaped = false;

  for (let i = 0; i < input.length; i++) {
    const ch = input[i];
    if (!inString) {
      out += ch;
      if (ch === "\"") {
        inString = true;
      }
      continue;
    }

    if (escaped) {
      out += ch;
      escaped = false;
      continue;
    }

    if (ch === "\\") {
      out += ch;
      escaped = true;
      continue;
    }

    if (ch === "\"") {
      out += ch;
      inString = false;
      continue;
    }

    if (ch === "\r") {
      if (input[i + 1] === "\n") {
        i += 1;
      }
      out += "\\n";
      continue;
    }

    if (ch === "\n") {
      out += "\\n";
      continue;
    }

    if (ch === "\t") {
      out += "\\t";
      continue;
    }

    out += ch;
  }

  return out;
}

/**
 * Repairs JSON text that had structural whitespace/quotes escaped as literal `\n`, `\r`, `\t`, `\"`
 * outside of JSON string values (e.g. `{\n  \"type\": \"service_account\"\n}`).
 */
function unescapeOuterJsonFormatting(input: string): string {
  return input.replace(/\\\\r\\\\n|\\\\n|\\r\\n|\\n|\\t|\\"/g, (token) => {
    switch (token) {
      case "\\\\r\\\\n":
      case "\\\\n":
        return "\\n";
      case "\\r\\n":
      case "\\n":
        return "\n";
      case "\\t":
        return "\t";
      case "\\\"":
        return "\"";
      default:
        return token;
    }
  });
}

function stripOuterWrapperNoise(raw: string): string {
  let cleaned = raw.replace(/^\uFEFF/, "").trim();

  // Strip accidental "FIREBASE_SERVICE_ACCOUNT_JSON=" prefix if pasted as KEY=VALUE
  if (/^FIREBASE_SERVICE_ACCOUNT_JSON\s*=/.test(cleaned)) {
    cleaned = cleaned.replace(/^FIREBASE_SERVICE_ACCOUNT_JSON\s*=/, "").trim();
  }

  // Strip optional markdown code fences (```json ... ```)
  if (cleaned.startsWith("```") && cleaned.endsWith("```")) {
    cleaned = cleaned.replace(/^```(?:json)?\s*/i, "").replace(/\s*```$/, "").trim();
  }

  return cleaned;
}

function tryJsonParseWithUnwrap(text: string): unknown {
  const attemptParse = (candidate: string): { ok: true; value: unknown } | { ok: false } => {
    const parsers = [
      () => JSON.parse(candidate),
      () => JSON.parse(escapeControlCharsInsideJsonStrings(candidate)),
      () => JSON.parse(escapeControlCharsInsideJsonStrings(unescapeOuterJsonFormatting(candidate))),
    ];
    for (const run of parsers) {
      try {
        return { ok: true, value: run() };
      } catch {
        // try next parser variant
      }
    }
    return { ok: false };
  };

  const first = attemptParse(text);
  if (!first.ok) return undefined;
  let current = first.value;

  // Handle double-serialized JSON strings (up to 3 levels deep)
  for (let depth = 0; depth < 3 && typeof current === "string"; depth++) {
    const inner = stripOuterWrapperNoise(current);
    const next = attemptParse(inner);
    if (!next.ok) break;
    current = next.value;
  }

  return current;
}

function tryDecodeBase64Utf8(raw: string): string | null {
  const compact = raw.replace(/[\r\n\s]+/g, "");
  if (!compact || compact.length % 4 === 1) return null;
  if (!/^[A-Za-z0-9+/_-]+={0,2}$/.test(compact)) return null;

  const normalized = compact.replace(/-/g, "+").replace(/_/g, "/");
  const padded = normalized + "=".repeat((4 - (normalized.length % 4)) % 4);
  const decoded = Buffer.from(padded, "base64").toString("utf8").replace(/^\uFEFF/, "").trim();
  return decoded.length > 0 ? decoded : null;
}

function unwrapCandidateRecord(value: unknown): JsonRecord | null {
  if (Array.isArray(value) && value.length === 1 && isPlainRecord(value[0])) {
    return value[0];
  }
  if (!isPlainRecord(value)) return null;

  const hasDirectFields =
    "project_id" in value || "projectId" in value || "client_email" in value || "clientEmail" in value;
  if (hasDirectFields) return value;

  for (const wrapperKey of [
    "serviceAccount",
    "service_account",
    "FIREBASE_SERVICE_ACCOUNT_JSON",
    "credentials",
  ]) {
    const nested = value[wrapperKey];
    if (isPlainRecord(nested)) return nested;
    if (typeof nested === "string") {
      const parsedNested = tryJsonParseWithUnwrap(stripOuterWrapperNoise(nested));
      if (isPlainRecord(parsedNested)) return parsedNested;
    }
  }
  return value;
}

export function normalizePrivateKeyPem(rawKey: string): string {
  return rawKey
    .replace(/\\\\r\\\\n/g, "\n")
    .replace(/\\r\\n/g, "\n")
    .replace(/\\\\n/g, "\n")
    .replace(/\\n/g, "\n")
    .replace(/\r\n/g, "\n")
    .replace(/\r/g, "\n")
    .trim()
    .concat("\n");
}

function safeKeyList(record: JsonRecord): string {
  return Object.keys(record)
    .map((k) => k.replace(/[^a-zA-Z0-9_]/g, "").slice(0, 32))
    .filter(Boolean)
    .slice(0, 15)
    .join(", ");
}

export function parseServiceAccountJson(rawEnvValue: string): ServiceAccount & {
  project_id: string;
  client_email: string;
  private_key: string;
} {
  const cleaned = stripOuterWrapperNoise(rawEnvValue);
  if (!cleaned) {
    throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is empty.");
  }

  const candidates: string[] = [cleaned];

  // URL-encoded JSON fallback
  if (cleaned.startsWith("%7B") || cleaned.startsWith("%22")) {
    try {
      const decodedUrl = stripOuterWrapperNoise(decodeURIComponent(cleaned));
      if (decodedUrl) candidates.push(decodedUrl);
    } catch {
      // ignore invalid URI sequences
    }
  }

  // Matching single-quoted, double-quoted, or backtick-wrapped payloads
  for (const base of [...candidates]) {
    if (
      (base.startsWith("'") && base.endsWith("'")) ||
      (base.startsWith("\"") && base.endsWith("\"")) ||
      (base.startsWith("`") && base.endsWith("`"))
    ) {
      const unwrapped = stripOuterWrapperNoise(base.slice(1, -1));
      if (unwrapped) candidates.push(unwrapped);
    }
  }

  // Unquoted JSON-escaped string (e.g. {\"type\":\"service_account\",...} or {\n \"type\": ...})
  for (const base of [...candidates]) {
    if (base.startsWith("{") && base.includes("\\\"")) {
      candidates.push(`"${base}"`);
      candidates.push(unescapeOuterJsonFormatting(base));
    }
  }

  // Base64 / Base64URL payloads (also checked after quote-stripping)
  for (const c of [...candidates]) {
    const decoded = tryDecodeBase64Utf8(c);
    if (decoded) {
      candidates.push(stripOuterWrapperNoise(decoded));
    }
  }

  let parsedRecord: JsonRecord | null = null;
  for (const candidate of candidates) {
    const parsed = tryJsonParseWithUnwrap(candidate);
    const unwrapped = unwrapCandidateRecord(parsed);
    if (unwrapped) {
      parsedRecord = unwrapped;
      break;
    }
  }

  if (!parsedRecord) {
    throw new Error(
      "FIREBASE_SERVICE_ACCOUNT_JSON could not be parsed as a valid JSON object or Base64-encoded service account JSON."
    );
  }

  if ("project_info" in parsedRecord && "client" in parsedRecord) {
    throw new Error(
      `Invalid FIREBASE_SERVICE_ACCOUNT_JSON: detected Firebase Android client config (google-services.json) with keys [${safeKeyList(parsedRecord)}]. Replace it in Render Environment with a Firebase Admin Service Account Private Key JSON (Firebase Console -> Project Settings -> Service accounts -> Generate new private key) containing top-level "project_id", "client_email", and "private_key".`
    );
  }

  if (("installed" in parsedRecord || "web" in parsedRecord) && !("project_id" in parsedRecord)) {
    throw new Error(
      `Invalid FIREBASE_SERVICE_ACCOUNT_JSON: detected an OAuth 2.0 client JSON ([${safeKeyList(parsedRecord)}]) instead of a Firebase Admin Service Account Private Key JSON.`
    );
  }

  const projectId =
    nonEmptyString(parsedRecord.project_id) ?? nonEmptyString(parsedRecord.projectId);
  if (!projectId) {
    throw new Error(
      `Invalid FIREBASE_SERVICE_ACCOUNT_JSON: missing non-empty string property "project_id" (parsed keys: [${safeKeyList(parsedRecord)}]).`
    );
  }

  const clientEmail =
    nonEmptyString(parsedRecord.client_email) ?? nonEmptyString(parsedRecord.clientEmail);
  if (!clientEmail) {
    throw new Error(
      `Invalid FIREBASE_SERVICE_ACCOUNT_JSON: missing non-empty string property "client_email" (parsed keys: [${safeKeyList(parsedRecord)}]).`
    );
  }

  const rawPrivateKey =
    nonEmptyString(parsedRecord.private_key) ?? nonEmptyString(parsedRecord.privateKey);
  if (!rawPrivateKey) {
    throw new Error(
      `Invalid FIREBASE_SERVICE_ACCOUNT_JSON: missing non-empty string property "private_key" (parsed keys: [${safeKeyList(parsedRecord)}]).`
    );
  }

  const privateKey = normalizePrivateKeyPem(rawPrivateKey);
  if (!privateKey.includes("BEGIN ") || !privateKey.includes("PRIVATE KEY")) {
    throw new Error(
      'Invalid FIREBASE_SERVICE_ACCOUNT_JSON: "private_key" is not a valid PEM private key.'
    );
  }

  return {
    projectId,
    clientEmail,
    privateKey,
    project_id: projectId,
    client_email: clientEmail,
    private_key: privateKey,
  };
}

export interface ResolvedFirebaseCredential {
  credential: Credential;
  source: "FIREBASE_SERVICE_ACCOUNT_JSON" | "FIREBASE_SERVICE_ACCOUNT_FILE" | "APPLICATION_DEFAULT";
  serviceAccountProjectId?: string;
}

export function resolveFirebaseCredential(
  env: NodeJS.ProcessEnv = process.env
): ResolvedFirebaseCredential {
  const rawJson = (env.FIREBASE_SERVICE_ACCOUNT_JSON || "").trim();
  if (rawJson.length > 0) {
    // Support Render Secret File path if a user sets the file path in FIREBASE_SERVICE_ACCOUNT_JSON
    if (
      !rawJson.startsWith("{") &&
      !rawJson.startsWith("\"") &&
      !rawJson.startsWith("'") &&
      (rawJson.startsWith("/") || rawJson.endsWith(".json")) &&
      fs.existsSync(rawJson)
    ) {
      const fileContent = fs.readFileSync(rawJson, "utf8");
      const sa = parseServiceAccountJson(fileContent);
      return {
        credential: cert(sa),
        source: "FIREBASE_SERVICE_ACCOUNT_FILE",
        serviceAccountProjectId: sa.projectId,
      };
    }

    const sa = parseServiceAccountJson(rawJson);
    return {
      credential: cert(sa),
      source: "FIREBASE_SERVICE_ACCOUNT_JSON",
      serviceAccountProjectId: sa.projectId,
    };
  }

  return {
    credential: applicationDefault(),
    source: "APPLICATION_DEFAULT",
  };
}
