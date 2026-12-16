// Builds the page with DOM calls and textContent only, never innerHTML: names and
// texts from the API can never be read as markup (no XSS), whatever they contain.

import type {
  DailyUptime,
  IncidentView,
  OverallState,
  ServiceState,
  ServiceStatus,
  StatusResponse,
  UptimeResponse,
} from './api';
import {
  formatDateTime,
  formatDay,
  formatDuration,
  formatPercent,
  formatTime,
  sameLocalDay,
  secondsBetween,
  uptimeLevel,
  type UptimeLevel,
} from './format';
import type { Messages } from './i18n';

export interface PageModel {
  status: StatusResponse;
  /** Per service; null when its history could not be loaded. */
  uptimes: Map<string, UptimeResponse | null>;
  incidents: IncidentView[];
  updatedAt: Date;
  /** The last refresh failed and this is older data. */
  stale: boolean;
}

export interface View {
  /** For dates and numbers: the browser's own variant, such as en-GB. */
  locale: string;
  t: Messages;
  now: Date;
}

const OVERALL_LEVEL: Record<OverallState, UptimeLevel> = {
  OPERATIONAL: 'ok',
  PARTIAL_OUTAGE: 'partial',
  MAJOR_OUTAGE: 'major',
  UNKNOWN: 'none',
};

const STATE_LEVEL: Record<ServiceState, UptimeLevel> = { UP: 'ok', DOWN: 'major', UNKNOWN: 'none' };

function el<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  className?: string,
  text?: string,
): HTMLElementTagNameMap[K] {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}

function time(iso: string, text: string): HTMLTimeElement {
  const node = el('time', undefined, text);
  node.dateTime = iso;
  return node;
}

/** A coloured mark plus a word: the state never depends on colour alone. */
function stateLabel(level: UptimeLevel, text: string): HTMLElement {
  const label = el('span', `state state--${level}`);
  const mark = el('span', 'state__mark');
  mark.setAttribute('aria-hidden', 'true');
  label.append(mark, text);
  return label;
}

export function renderPage(root: HTMLElement, model: PageModel, view: View): void {
  const { t, locale } = view;
  const { status } = model;
  const tooltip = el('div', 'tooltip');
  tooltip.setAttribute('role', 'tooltip');
  tooltip.hidden = true;

  const header = el('header', 'top');
  const updated = el('p', 'top__updated', t.updated(formatTime(model.updatedAt, locale)));
  header.append(el('h1', 'top__title', status.title), updated);

  const banner = el('section', `banner banner--${OVERALL_LEVEL[status.overall]}`);
  banner.setAttribute('role', 'status');
  const bannerMark = el('span', 'banner__mark');
  bannerMark.setAttribute('aria-hidden', 'true');
  banner.append(bannerMark, el('p', 'banner__text', t.overall[status.overall]));

  const parts: HTMLElement[] = [header, banner];
  if (model.stale) {
    parts.push(el('p', 'notice', t.stale(formatTime(model.updatedAt, locale))));
  }
  parts.push(servicesSection(model, view, tooltip), incidentsSection(model.incidents, view));
  parts.push(el('footer', 'foot', t.footer), tooltip);

  root.replaceChildren(...parts);
  root.removeAttribute('aria-busy');
}

function servicesSection(model: PageModel, view: View, tooltip: HTMLElement): HTMLElement {
  const section = el('section', 'block');
  section.setAttribute('aria-labelledby', 'services-title');
  const title = el('h2', 'block__title', view.t.services);
  title.id = 'services-title';
  section.append(title);

  if (model.status.services.length === 0) {
    section.append(el('p', 'empty', view.t.noServices));
    return section;
  }
  const list = el('ul', 'services');
  for (const service of model.status.services) {
    list.append(serviceItem(service, model.uptimes.get(service.name) ?? null, view, tooltip));
  }
  section.append(list);
  return section;
}

function serviceItem(
  service: ServiceStatus,
  uptime: UptimeResponse | null,
  view: View,
  tooltip: HTMLElement,
): HTMLElement {
  const { t, locale, now } = view;
  const item = el('li', 'service');
  const head = el('div', 'service__head');
  head.append(
    el('h3', 'service__name', service.name),
    stateLabel(STATE_LEVEL[service.state], t.state[service.state]),
  );
  item.append(head);

  if (service.downSince) {
    const since = el('p', 'service__alert');
    const duration = formatDuration(secondsBetween(service.downSince, now));
    since.append(time(service.downSince, t.downSince(formatTime(service.downSince, locale), duration)));
    item.append(since);
  }

  if (uptime && uptime.daily.length > 0) {
    item.append(bars(uptime, view, tooltip), axis(uptime, view));
  }

  const meta: string[] = [];
  if (service.uptime24h !== null) meta.push(t.uptime24h(formatPercent(service.uptime24h, locale)));
  if (service.lastCheckedAt) meta.push(t.lastCheck(formatTime(service.lastCheckedAt, locale)));
  if (service.lastResponseTimeMs !== null) meta.push(t.responseTime(service.lastResponseTimeMs));
  if (meta.length > 0) {
    // Each piece stays on one line; on a phone the line breaks between pieces.
    const line = el('p', 'service__meta');
    meta.forEach((text, i) => line.append(...(i > 0 ? [' · '] : []), el('span', undefined, text)));
    item.append(line);
  }
  return item;
}

function bars(uptime: UptimeResponse, view: View, tooltip: HTMLElement): HTMLElement {
  const { t, locale } = view;
  const strip = el('div', 'bars');
  strip.style.setProperty('--days', String(uptime.daily.length));
  const badDays = uptime.daily.filter((day) => day.checks > day.upChecks).length;
  const total = uptime.uptime === null ? t.noData : formatPercent(uptime.uptime, locale);
  // One summary for screen readers instead of 90 separate bars.
  strip.setAttribute('role', 'img');
  strip.setAttribute('aria-label', t.barsLabel(uptime.daily.length, total, badDays));

  for (const day of uptime.daily) {
    const bar = el('span', `bar bar--${uptimeLevel(day.uptime)}`);
    bar.dataset.tip = dayTip(day, view);
    strip.append(bar);
  }
  const show = (event: PointerEvent) => {
    const bar = (event.target as Element).closest<HTMLElement>('.bar');
    if (bar?.dataset.tip) showTooltip(tooltip, bar, bar.dataset.tip);
  };
  strip.addEventListener('pointerover', show);
  strip.addEventListener('pointerdown', show);
  strip.addEventListener('pointerleave', () => (tooltip.hidden = true));
  return strip;
}

function dayTip(day: DailyUptime, view: View): string {
  const { t, locale } = view;
  const date = formatDay(day.day, locale);
  if (day.uptime === null) return `${date}\n${t.noData}`;
  return `${date} · ${formatPercent(day.uptime, locale)}\n${t.dayChecks(day.upChecks, day.checks)}`;
}

function showTooltip(tooltip: HTMLElement, bar: HTMLElement, text: string): void {
  tooltip.textContent = text;
  tooltip.hidden = false;
  const box = bar.getBoundingClientRect();
  const width = tooltip.offsetWidth;
  const left = Math.min(Math.max(8, box.left + box.width / 2 - width / 2), window.innerWidth - width - 8);
  tooltip.style.left = `${left}px`;
  tooltip.style.top = `${box.top - tooltip.offsetHeight - 8}px`;
}

function axis(uptime: UptimeResponse, view: View): HTMLElement {
  const { t, locale } = view;
  const row = el('div', 'axis');
  const total = uptime.uptime === null ? t.noData : t.uptime(formatPercent(uptime.uptime, locale));
  row.append(
    el('span', undefined, t.daysAgo(uptime.daily.length)),
    el('span', 'axis__total', total),
    el('span', undefined, t.today),
  );
  return row;
}

function incidentsSection(incidents: IncidentView[], view: View): HTMLElement {
  const { t, locale, now } = view;
  const section = el('section', 'block');
  section.setAttribute('aria-labelledby', 'incidents-title');
  const title = el('h2', 'block__title', t.incidents);
  title.id = 'incidents-title';
  section.append(title);

  if (incidents.length === 0) {
    section.append(el('p', 'empty', t.noIncidents));
    return section;
  }
  const list = el('ul', 'incidents');
  for (const incident of incidents) {
    const item = el('li', 'incident');
    const head = el('div', 'incident__head');
    head.append(
      el('span', 'incident__service', incident.service),
      stateLabel(incident.open ? 'major' : 'ok', incident.open ? t.ongoing : t.resolved),
    );
    const when = el('p', 'incident__when');
    when.append(time(incident.startedAt, formatDateTime(incident.startedAt, locale)));
    if (incident.resolvedAt) {
      const end = sameLocalDay(incident.startedAt, incident.resolvedAt)
        ? formatTime(incident.resolvedAt, locale)
        : formatDateTime(incident.resolvedAt, locale);
      when.append(' – ', time(incident.resolvedAt, end));
    }
    const seconds = incident.open ? secondsBetween(incident.startedAt, now) : incident.durationSeconds;
    when.append(` · ${incident.open ? formatDuration(seconds) : t.lasted(formatDuration(seconds))}`);
    item.append(head, when);
    list.append(item);
  }
  section.append(list);
  return section;
}

export function renderError(root: HTMLElement, t: Messages, retry: () => void): void {
  const box = el('section', 'banner banner--none');
  box.setAttribute('role', 'alert');
  const button = el('button', 'button', t.retry);
  button.type = 'button';
  button.addEventListener('click', retry);
  box.append(el('p', 'banner__text', t.loadError), button);
  root.replaceChildren(box);
  root.removeAttribute('aria-busy');
}
