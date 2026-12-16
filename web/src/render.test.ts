// @vitest-environment jsdom
import { beforeEach, describe, expect, it } from 'vitest';
import type { IncidentView, StatusResponse, UptimeResponse } from './api';
import { messages } from './i18n';
import { renderError, renderPage, type PageModel } from './render';

const NOW = new Date('2026-12-16T12:00:00Z');
const view = { locale: 'en-GB', t: messages('en'), now: NOW };

function days(count: number, overrides: Record<number, [number, number]> = {}): UptimeResponse['daily'] {
  return Array.from({ length: count }, (_, i) => {
    const day = new Date(NOW.getTime() - (count - 1 - i) * 86_400_000).toISOString().slice(0, 10);
    const [checks, upChecks] = overrides[i] ?? [1440, 1440];
    return { day, checks, upChecks, uptime: checks === 0 ? null : Math.round((upChecks / checks) * 10000) / 100 };
  });
}

function model(overrides: Partial<PageModel> = {}): PageModel {
  const status: StatusResponse = {
    title: 'Example status',
    overall: 'PARTIAL_OUTAGE',
    generatedAt: NOW.toISOString(),
    services: [
      {
        name: 'api',
        state: 'UP',
        lastCheckedAt: '2026-12-16T11:59:30Z',
        lastResponseTimeMs: 182,
        uptime24h: 100,
        uptime90d: 99.9,
        downSince: null,
      },
      {
        name: 'worker',
        state: 'DOWN',
        lastCheckedAt: '2026-12-16T11:59:30Z',
        lastResponseTimeMs: 10000,
        uptime24h: 98.3,
        uptime90d: 99.98,
        downSince: '2026-12-16T11:36:00Z',
      },
    ],
  };
  const incidents: IncidentView[] = [
    { id: 2, service: 'worker', startedAt: '2026-12-16T11:36:00Z', resolvedAt: null, open: true, durationSeconds: 1440 },
    {
      id: 1,
      service: 'api',
      startedAt: '2026-12-11T03:12:00Z',
      resolvedAt: '2026-12-11T03:20:00Z',
      open: false,
      durationSeconds: 480,
    },
  ];
  return {
    status,
    uptimes: new Map([
      ['api', { service: 'api', days: 90, uptime: 99.9, daily: days(90, { 0: [0, 0], 84: [1440, 1300] }) }],
      ['worker', null],
    ]),
    incidents,
    updatedAt: NOW,
    stale: false,
    ...overrides,
  };
}

describe('renderPage', () => {
  let root: HTMLElement;

  beforeEach(() => {
    root = document.createElement('main');
    root.setAttribute('aria-busy', 'true');
  });

  it('shows the title and the overall state', () => {
    renderPage(root, model(), view);

    expect(root.querySelector('h1')?.textContent).toBe('Example status');
    const banner = root.querySelector('.banner');
    expect(banner?.classList).toContain('banner--partial');
    expect(banner?.textContent).toBe('Partial outage');
    expect(root.hasAttribute('aria-busy')).toBe(false);
  });

  it('draws one bar per day, coloured by that day', () => {
    renderPage(root, model(), view);

    const bars = root.querySelectorAll<HTMLElement>('.service:first-child .bar');
    expect(bars).toHaveLength(90);
    expect(bars[0]?.classList).toContain('bar--none');
    expect(bars[84]?.classList).toContain('bar--major'); // 90.28 %
    expect(bars[89]?.classList).toContain('bar--ok');
    expect(bars[84]?.dataset.tip).toBe('11 Dec 2026 · 90.28%\n1300 of 1440 checks OK');
    expect(root.querySelector('.bars')?.getAttribute('aria-label')).toBe(
      'Uptime in the last 90 days: 99.9%. Days with failures: 1.',
    );
  });

  it('says since when a service is down, and still shows a service without history', () => {
    renderPage(root, model(), view);

    const worker = root.querySelectorAll('.service')[1];
    expect(worker?.querySelector('.state')?.textContent).toBe('Down');
    expect(worker?.querySelector('.service__alert')?.textContent).toMatch(/^Down since .+ \(24 min\)$/);
    expect(worker?.querySelector('.bars')).toBeNull();
  });

  it('lists incidents, ongoing ones first as the API sends them', () => {
    renderPage(root, model(), view);

    const items = [...root.querySelectorAll('.incident')].map((item) => item.textContent);
    expect(items[0]).toMatch(/^workerOngoing.+ · 24 min$/);
    // Same day: the end shows only the time.
    expect(items[1]).toMatch(/^apiResolved\d+ Dec, \d\d:\d\d – \d\d:\d\d · lasted 8 min$/);
  });

  it('treats names from the API as text, never as markup', () => {
    const evil = '<img src=x onerror="alert(1)">';
    const base = model();
    const services = [{ ...base.status.services[0]!, name: evil }];
    renderPage(root, { ...base, status: { ...base.status, services }, uptimes: new Map() }, view);

    expect(root.querySelector('img')).toBeNull();
    expect(root.querySelector('.service__name')?.textContent).toBe(evil);
  });

  it('warns when the data is old, and shows empty states', () => {
    const base = model();
    renderPage(root, { ...base, stale: true, incidents: [], status: { ...base.status, services: [] } }, view);

    expect(root.querySelector('.notice')?.textContent).toMatch(/^Could not refresh/);
    expect([...root.querySelectorAll('.empty')].map((e) => e.textContent)).toEqual([
      'No services are being monitored.',
      'No incidents recorded.',
    ]);
  });
});

describe('renderError', () => {
  it('offers to try again', () => {
    const root = document.createElement('main');
    let retried = 0;
    renderError(root, messages('es'), () => retried++);

    expect(root.textContent).toContain('No se ha podido cargar el estado.');
    root.querySelector('button')?.click();
    expect(retried).toBe(1);
  });
});
