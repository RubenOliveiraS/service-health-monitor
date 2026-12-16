import type { OverallState, ServiceState } from './api';

export type Locale = 'en' | 'es';

export interface Messages {
  overall: Record<OverallState, string>;
  state: Record<ServiceState, string>;
  services: string;
  noServices: string;
  uptime: (percent: string) => string;
  uptime24h: (percent: string) => string;
  lastCheck: (time: string) => string;
  responseTime: (ms: number) => string;
  downSince: (time: string, duration: string) => string;
  daysAgo: (days: number) => string;
  today: string;
  noData: string;
  dayChecks: (up: number, total: number) => string;
  barsLabel: (days: number, uptime: string, badDays: number) => string;
  incidents: string;
  noIncidents: string;
  ongoing: string;
  resolved: string;
  lasted: (duration: string) => string;
  updated: (time: string) => string;
  stale: (time: string) => string;
  loadError: string;
  retry: string;
  footer: string;
}

const en: Messages = {
  overall: {
    OPERATIONAL: 'All systems operational',
    PARTIAL_OUTAGE: 'Partial outage',
    MAJOR_OUTAGE: 'Major outage',
    UNKNOWN: 'No data yet',
  },
  state: { UP: 'Operational', DOWN: 'Down', UNKNOWN: 'No data' },
  services: 'Services',
  noServices: 'No services are being monitored.',
  uptime: (p) => `${p} uptime`,
  uptime24h: (p) => `Last 24 h: ${p}`,
  lastCheck: (t) => `Last check ${t}`,
  responseTime: (ms) => `${ms} ms`,
  downSince: (t, d) => `Down since ${t} (${d})`,
  daysAgo: (n) => `${n} days ago`,
  today: 'Today',
  noData: 'No data',
  dayChecks: (up, total) => `${up} of ${total} checks OK`,
  barsLabel: (n, p, bad) => `Uptime in the last ${n} days: ${p}. Days with failures: ${bad}.`,
  incidents: 'Recent incidents',
  noIncidents: 'No incidents recorded.',
  ongoing: 'Ongoing',
  resolved: 'Resolved',
  lasted: (d) => `lasted ${d}`,
  updated: (t) => `Updated ${t}`,
  stale: (t) => `Could not refresh. Showing data from ${t}.`,
  loadError: 'The status could not be loaded.',
  retry: 'Try again',
  footer: 'Uptime is the share of successful checks. Days are in UTC. This page refreshes every minute.',
};

const es: Messages = {
  overall: {
    OPERATIONAL: 'Todos los servicios funcionan',
    PARTIAL_OUTAGE: 'Caída parcial',
    MAJOR_OUTAGE: 'Caída general',
    UNKNOWN: 'Todavía no hay datos',
  },
  state: { UP: 'Funciona', DOWN: 'Caído', UNKNOWN: 'Sin datos' },
  services: 'Servicios',
  noServices: 'No se vigila ningún servicio.',
  uptime: (p) => `${p} de disponibilidad`,
  uptime24h: (p) => `Últimas 24 h: ${p}`,
  lastCheck: (t) => `Última comprobación ${t}`,
  responseTime: (ms) => `${ms} ms`,
  downSince: (t, d) => `Caído desde las ${t} (${d})`,
  daysAgo: (n) => `Hace ${n} días`,
  today: 'Hoy',
  noData: 'Sin datos',
  dayChecks: (up, total) => `${up} de ${total} comprobaciones correctas`,
  barsLabel: (n, p, bad) => `Disponibilidad de los últimos ${n} días: ${p}. Días con fallos: ${bad}.`,
  incidents: 'Incidencias recientes',
  noIncidents: 'No hay incidencias registradas.',
  ongoing: 'En curso',
  resolved: 'Resuelta',
  lasted: (d) => `duró ${d}`,
  updated: (t) => `Actualizado a las ${t}`,
  stale: (t) => `No se ha podido actualizar. Datos de las ${t}.`,
  loadError: 'No se ha podido cargar el estado.',
  retry: 'Reintentar',
  footer:
    'La disponibilidad es el porcentaje de comprobaciones correctas. Los días van en UTC. La página se actualiza cada minuto.',
};

const MESSAGES: Record<Locale, Messages> = { en, es };

/** The first of the browser's languages that the page speaks, else English. */
export function pickLocale(languages: readonly string[]): Locale {
  for (const language of languages) {
    const base = language.toLowerCase().split('-')[0];
    if (base === 'es' || base === 'en') return base;
  }
  return 'en';
}

/**
 * The browser's own variant of that language, for dates and numbers: en-GB gets a
 * 24-hour clock and en-US a 12-hour one, while both read the English texts.
 */
export function formattingLocale(languages: readonly string[], locale: Locale): string {
  return languages.find((language) => language.toLowerCase().split('-')[0] === locale) ?? locale;
}

export function messages(locale: Locale): Messages {
  return MESSAGES[locale];
}
