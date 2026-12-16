// Types of the monitor's public API (ApiModels.java) and the calls the page makes.

export type ServiceState = 'UP' | 'DOWN' | 'UNKNOWN';
export type OverallState = 'OPERATIONAL' | 'PARTIAL_OUTAGE' | 'MAJOR_OUTAGE' | 'UNKNOWN';

export interface ServiceStatus {
  name: string;
  state: ServiceState;
  lastCheckedAt: string | null;
  lastResponseTimeMs: number | null;
  uptime24h: number | null;
  uptime90d: number | null;
  downSince: string | null;
}

export interface StatusResponse {
  title: string;
  overall: OverallState;
  generatedAt: string;
  services: ServiceStatus[];
}

export interface DailyUptime {
  day: string; // yyyy-mm-dd, UTC
  checks: number;
  upChecks: number;
  uptime: number | null;
}

export interface UptimeResponse {
  service: string;
  days: number;
  uptime: number | null;
  daily: DailyUptime[];
}

export interface IncidentView {
  id: number;
  service: string;
  startedAt: string;
  resolvedAt: string | null;
  open: boolean;
  durationSeconds: number;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export class ApiError extends Error {
  readonly status: number;

  constructor(url: string, status: number) {
    super(`${url} answered HTTP ${status}`);
    this.name = 'ApiError';
    this.status = status;
  }
}

const TIMEOUT_MS = 10_000;

async function getJson<T>(url: string): Promise<T> {
  const response = await fetch(url, {
    headers: { Accept: 'application/json' },
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });
  if (!response.ok) {
    throw new ApiError(url, response.status);
  }
  return (await response.json()) as T;
}

export const getStatus = () => getJson<StatusResponse>('/api/status');

export const getUptime = (service: string, days: number) =>
  getJson<UptimeResponse>(`/api/services/${encodeURIComponent(service)}/uptime?days=${days}`);

export const getIncidents = (size: number) => getJson<Page<IncidentView>>(`/api/incidents?size=${size}`);
