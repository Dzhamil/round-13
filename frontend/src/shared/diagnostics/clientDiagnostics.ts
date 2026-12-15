export const REQUEST_ID_HEADER = "X-Request-Id";
const STORAGE_KEY = "round13.diagnostics.v1";
const MAX_EVENTS = 20;
const MAX_AGE_MS = 15 * 24 * 60 * 60 * 1000;
const ID = /^[a-f\d]{32}$|^[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12}$/i;

export type DiagnosticEvent = {
    eventId: string; requestId: string; errorCode: string; stage: string; path: string;
    method?: string; httpStatus?: number; durationMs?: number; appVersion: string;
    message?: string; stackTrace?: string; queuedAt: number;
};
type EventInput = Pick<DiagnosticEvent, "errorCode" | "stage"> & Partial<DiagnosticEvent>;
let memory: DiagnosticEvent[] = [];
let flushing = false;
let timer: ReturnType<typeof setTimeout> | undefined;
let failures = 0;
let installed = false;
let loaded = false;
const reported = new WeakSet<object>();

export function newRequestId(): string {
    if (typeof globalThis.crypto?.randomUUID === "function") return crypto.randomUUID();
    return "10000000-1000-4000-8000-100000000000".replace(/[018]/g, c =>
        (Number(c) ^ Math.floor(Math.random() * 16) >> Number(c) / 4).toString(16));
}

export function safeDiagnosticText(value: unknown, limit = 1000): string {
    return String(value ?? "")
        .replace(/(?:Bearer\s+)[\w.+/~=-]+/gi, "Bearer [redacted]")
        .replace(/\beyJ[\w-]+\.[\w-]+\.[\w-]+\b/g, "[redacted]")
        .replace(/(["']?(?:password|pass|token|secret|authorization|cookie|signature|hash)["']?\s*[=:]\s*)(?:"[^"]*"|'[^']*'|[^\s,&}]+)/gi, "$1[redacted]")
        .replace(/https?:\/\/[^\s)]+/g, url => { try { const u = new URL(url); return u.origin + u.pathname; } catch { return "[url]"; } })
        .replace(/(?<!\w)(?:\+?[78][ ()-]*)?(?:\d[ ()-]*){10,11}(?!\w)/g, "[redacted]")
        .replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g, "").slice(0, limit);
}

export function diagnosticPath(value: string): string {
    try { return new URL(value, location.origin).pathname.slice(0, 512); } catch { return "/unknown"; }
}

function readQueue(): DiagnosticEvent[] {
    if (!loaded) try {
        loaded = true;
        const raw = localStorage.getItem(STORAGE_KEY);
        if (raw && raw.length < 400_000) {
            const parsed: unknown = JSON.parse(raw);
            if (Array.isArray(parsed)) memory = parsed.filter((e): e is DiagnosticEvent =>
                e && typeof e === "object" && typeof e.eventId === "string" && ID.test(e.eventId)
                && typeof e.requestId === "string" && ID.test(e.requestId)
                && typeof e.queuedAt === "number" && typeof e.errorCode === "string"
                && typeof e.stage === "string" && typeof e.path === "string").slice(-MAX_EVENTS);
        }
    } catch { /* Memory still permits diagnostics when browser storage is unavailable. */ }
    return memory.filter(e => e.queuedAt > Date.now() - MAX_AGE_MS && e.queuedAt <= Date.now());
}

function saveQueue(queue: DiagnosticEvent[]): void {
    memory = queue.slice(-MAX_EVENTS);
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(memory)); } catch { /* Do not break the original action. */ }
}

function schedule(delay = 0): void {
    if (timer !== undefined || !navigator.onLine) return;
    timer = setTimeout(() => { timer = undefined; void flushDiagnostics(); }, delay);
}

export function reportDiagnostic(input: EventInput, cause?: unknown): string {
    const requestId = input.requestId && ID.test(input.requestId) ? input.requestId : newRequestId();
    try {
        if (typeof cause === "object" && cause !== null) {
            if (reported.has(cause)) return requestId;
            reported.add(cause);
        }
        const event: DiagnosticEvent = {
            eventId: newRequestId(), requestId, queuedAt: Date.now(),
            errorCode: input.errorCode.slice(0, 64), stage: input.stage.slice(0, 64),
            path: diagnosticPath(input.path ?? location.pathname), method: input.method,
            httpStatus: input.httpStatus, durationMs: input.durationMs,
            appVersion: import.meta.env.VITE_RELEASE ?? "unknown",
            message: safeDiagnosticText(input.message), stackTrace: safeDiagnosticText(input.stackTrace, 8000),
        };
        saveQueue([...readQueue(), event]);
        schedule();
    } catch { /* Reporting cannot prevent login or mask its original failure. */ }
    return requestId;
}

export async function flushDiagnostics(): Promise<void> {
    if (flushing || !navigator.onLine) return;
    flushing = true;
    try {
        const event = readQueue()[0];
        if (!event) { saveQueue([]); return; }
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 5000);
        let response: Response;
        try {
            const payload = {
                eventId: event.eventId, requestId: event.requestId, errorCode: event.errorCode, stage: event.stage,
                path: diagnosticPath(event.path), method: event.method, httpStatus: event.httpStatus,
                durationMs: event.durationMs, appVersion: safeDiagnosticText(event.appVersion, 64),
                message: safeDiagnosticText(event.message), stackTrace: safeDiagnosticText(event.stackTrace, 8000),
            };
            response = await fetch("/api/diagnostics/client-events", {
                method: "POST", credentials: "omit", redirect: "error", signal: controller.signal,
                headers: { "Content-Type": "application/json", [REQUEST_ID_HEADER]: newRequestId() },
                body: JSON.stringify(payload),
            });
        } finally { clearTimeout(timeout); }
        if (response.ok || response.status === 400 || response.status === 413) {
            saveQueue(readQueue().filter(e => e.eventId !== event.eventId)); failures = 0;
        } else { failures++; }
    } catch { failures++; }
    finally {
        flushing = false;
        if (readQueue().length) schedule(failures ? Math.min(900_000, 10_000 * 2 ** Math.min(failures, 7)) : 100);
    }
}

export function installBrowserDiagnostics(): void {
    if (installed) return;
    installed = true;
    window.addEventListener("online", () => { if (timer !== undefined) clearTimeout(timer); timer = undefined; schedule(); });
    window.addEventListener("error", event => {
        if (event.error) reportDiagnostic({ errorCode: "JAVASCRIPT_ERROR", stage: "browser_runtime",
            message: event.message, stackTrace: event.error?.stack }, event.error);
    });
    window.addEventListener("unhandledrejection", event => reportDiagnostic({
        errorCode: "UNHANDLED_REJECTION", stage: "browser_runtime", message: event.reason?.message ?? String(event.reason),
        stackTrace: event.reason?.stack,
    }, event.reason));
    schedule();
}
