import './styles.css';
import { getIncidents, getStatus, getUptime } from './api';
import { formattingLocale, messages, pickLocale } from './i18n';
import { renderError, renderPage, type PageModel } from './render';

const REFRESH_MS = 60_000;
const DAYS = 90;
const INCIDENTS = 10;

const languages = navigator.languages.length > 0 ? navigator.languages : [navigator.language];
const textLocale = pickLocale(languages);
const locale = formattingLocale(languages, textLocale);
const t = messages(textLocale);
const root = document.getElementById('app') as HTMLElement;
document.documentElement.lang = textLocale;

let last: PageModel | null = null;
let loading = false;

async function load(): Promise<PageModel> {
  const status = await getStatus();
  const [uptimes, incidents] = await Promise.all([
    // A service whose history fails still shows its state.
    Promise.all(status.services.map((s) => getUptime(s.name, DAYS).catch(() => null))),
    getIncidents(INCIDENTS),
  ]);
  return {
    status,
    uptimes: new Map(status.services.map((s, i) => [s.name, uptimes[i] ?? null])),
    incidents: incidents.content,
    updatedAt: new Date(),
    stale: false,
  };
}

async function refresh(): Promise<void> {
  if (loading) return;
  loading = true;
  try {
    last = await load();
    renderPage(root, last, { locale, t, now: new Date() });
    document.title = `${t.overall[last.status.overall]} · ${last.status.title}`;
  } catch (error) {
    console.error(error);
    if (last) {
      // Keep showing what we had, and say how old it is.
      renderPage(root, { ...last, stale: true }, { locale, t, now: new Date() });
    } else {
      renderError(root, t, () => void refresh());
    }
  } finally {
    loading = false;
  }
}

// Refresh every minute while the tab is visible, and at once when it comes back.
setInterval(() => {
  if (!document.hidden) void refresh();
}, REFRESH_MS);
document.addEventListener('visibilitychange', () => {
  if (!document.hidden && last && Date.now() - last.updatedAt.getTime() >= REFRESH_MS) void refresh();
});

void refresh();
