import {
  STORAGE_KEY, GOALS, BUILDING_NAMES, RESEARCH_NAMES, HERO_RARITIES, HERO_ROLES,
  TROOP_TYPES, EVENT_TAGS, createDemoState, uid
} from './data.js';
import {
  DEFAULT_WEIGHTS, FACTOR_LABELS, PLANNER_ASSUMPTIONS, PINNED_GOALS,
  scoreCandidates, buildPlan, heroAdvice, eventAdvice, resolveCost,
  levelOf, researchLevel, nextEventFor, clamp
} from './rules.js';

/* ------------------------------------------------------------------ constants */

const RESOURCE_META = [
  { key: 'food', label: 'Food', icon: '🌾' },
  { key: 'wood', label: 'Wood', icon: '🪵' },
  { key: 'steel', label: 'Steel', icon: '⚙️' },
  { key: 'gasoline', label: 'Gasoline', icon: '⛽' },
  { key: 'gems', label: 'Gems', icon: '💎' },
  { key: 'stamina', label: 'Stamina', icon: '⚡' }
];

const SPEEDUP_META = [
  { key: 'construction', label: 'Construction' },
  { key: 'research', label: 'Research' },
  { key: 'training', label: 'Training' },
  { key: 'healing', label: 'Healing' }
];

const app = document.getElementById('app');
const tabs = document.getElementById('tabs');

let state = loadState();
let activeTab = 'dashboard';
let compareIds = [];
let screenshotPreview = null;

/* ------------------------------------------------------------------- helpers */

function loadState() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return createDemoState();
    const parsed = JSON.parse(raw);
    return parsed && parsed.profile ? normalizeState(parsed) : createDemoState();
  } catch (error) {
    console.warn('Could not read saved data, starting from demo data.', error);
    return createDemoState();
  }
}

function normalizeState(raw) {
  const base = createDemoState();
  const merged = { ...base, ...raw };
  merged.profile = { ...base.profile, ...(raw.profile || {}) };
  merged.buildings = Array.isArray(raw.buildings) && raw.buildings.length ? raw.buildings : base.buildings;
  merged.research = Array.isArray(raw.research) ? raw.research : [];
  merged.troops = Array.isArray(raw.troops) ? raw.troops : [];
  merged.queues = Array.isArray(raw.queues) ? raw.queues : [];
  merged.events = Array.isArray(raw.events) ? raw.events : [];
  merged.resources = {
    ...base.resources,
    ...(raw.resources || {}),
    speedups: { ...base.resources.speedups, ...(raw.resources?.speedups || {}) }
  };
  merged.heroes = (Array.isArray(raw.heroes) ? raw.heroes : []).map((hero) => ({
    id: hero.id || uid('h'),
    name: hero.name || 'Hero',
    level: num(hero.level, 50),
    rarity: HERO_RARITIES.includes(hero.rarity) ? hero.rarity : 'Rare',
    troopType: TROOP_TYPES.includes(hero.troopType) ? hero.troopType : 'Infantry',
    role: HERO_ROLES.includes(hero.role) ? hero.role : 'Damage',
    skills: Array.isArray(hero.skills) && hero.skills.length ? hero.skills.slice(0, 5).map((value) => clamp(num(value), 0, 10)) : [1, 1, 1, 1, 1],
    fragments: Math.max(0, num(hero.fragments)),
    stars: clamp(num(hero.stars, 3), 0, 10),
    pve: clamp(num(hero.pve, 5), 1, 10),
    pvp: clamp(num(hero.pvp, 5), 1, 10),
    utility: clamp(num(hero.utility, 5), 1, 10)
  }));
  merged.costs = raw.costs && typeof raw.costs === 'object' ? raw.costs : {};
  merged.weights = raw.weights && typeof raw.weights === 'object' ? raw.weights : null;
  return merged;
}

function save() {
  state.lastSaved = Date.now();
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch (error) {
    toast('Could not save locally — storage may be full.');
  }
}

function commit(message) {
  save();
  render();
  if (message) toast(message);
}

function esc(value) {
  return String(value ?? '').replace(/[&<>"']/g, (character) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[character]));
}

function num(value, fallback = 0) {
  const parsed = Number(String(value ?? '').replace(/[^0-9.-]/g, ''));
  return Number.isFinite(parsed) ? parsed : fallback;
}

function fmtNum(value) {
  return new Intl.NumberFormat('en-US', { maximumFractionDigits: 0 }).format(Math.round(Number(value) || 0));
}

function shortNum(value) {
  const number = Number(value) || 0;
  if (number >= 1e9) return `${(number / 1e9).toFixed(2)}B`;
  if (number >= 1e6) return `${(number / 1e6).toFixed(2)}M`;
  if (number >= 1e3) return `${(number / 1e3).toFixed(1)}K`;
  return fmtNum(number);
}

function fmtMinutes(minutes) {
  const total = Math.max(0, Math.round(Number(minutes) || 0));
  if (total === 0) return 'instant';
  const days = Math.floor(total / 1440);
  const hours = Math.floor((total % 1440) / 60);
  const mins = total % 60;
  if (days) return `${days}d ${hours}h`;
  if (hours) return `${hours}h ${mins}m`;
  return `${mins}m`;
}

function fmtCountdown(ms) {
  if (!Number.isFinite(ms) || ms <= 0) return 'expired';
  const total = Math.floor(ms / 1000);
  const days = Math.floor(total / 86400);
  const hours = Math.floor((total % 86400) / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const seconds = total % 60;
  if (days > 0) return `${days}d ${String(hours).padStart(2, '0')}h ${String(minutes).padStart(2, '0')}m`;
  if (hours > 0) return `${hours}h ${String(minutes).padStart(2, '0')}m ${String(seconds).padStart(2, '0')}s`;
  return `${minutes}m ${String(seconds).padStart(2, '0')}s`;
}

function toLocalInput(timestamp) {
  if (!timestamp) return '';
  const date = new Date(Number(timestamp));
  if (Number.isNaN(date.getTime())) return '';
  const pad = (part) => String(part).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function nextDailyReset() {
  const now = new Date();
  const resetHour = clamp(state.profile.dailyResetUtcHour ?? 0, 0, 23);
  const today = Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate(), resetHour, 0, 0);
  return today > now.getTime() ? today : today + 86400000;
}

function goalLabel() {
  return GOALS.find((goal) => goal.id === state.profile.goal)?.label || 'Balanced development';
}

function confidencePill(confidence) {
  const klass = confidence === 'high' ? 'ok' : confidence === 'low' ? 'danger' : 'warn';
  return `<span class="pill ${klass}">${esc(confidence)} confidence</span>`;
}

function updateCountdowns() {
  document.querySelectorAll('[data-countdown]').forEach((element) => {
    const until = Number(element.dataset.countdown);
    if (!until) {
      element.textContent = '—';
      return;
    }
    element.textContent = fmtCountdown(until - Date.now());
    element.classList.toggle('expired', until <= Date.now());
  });
}

let toastTimer = null;
function emptyState(message) {
  return `<p class="empty">${esc(message)}</p>`;
}

function emptyCard(message) {
  return `<article class="card">${emptyState(message)}</article>`;
}

function queueSummary(type) {
  const queue = state.queues.find((item) => item.type === type);
  if (!queue) return '—';
  if (Number(queue.busyUntil) > Date.now()) {
    return `<span class="countdown" data-countdown="${queue.busyUntil}">—</span>`;
  }
  return `<span class="ok">Idle</span> · ${queue.used}/${queue.capacity}`;
}

function toast(message) {
  const element = document.getElementById('toast');
  if (!element) return;
  element.textContent = message;
  element.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { element.hidden = true; }, 2600);
}

/* --------------------------------------------------------------------- shell */

function render() {
  tabs.querySelectorAll('button[data-tab]').forEach((button) => {
    button.classList.toggle('active', button.dataset.tab === activeTab);
  });
  const views = {
    dashboard: dashboardView,
    recommendations: recommendationsView,
    planner: plannerView,
    heroes: heroesView,
    resources: resourcesView,
    events: eventsView,
    settings: settingsView
  };
  app.innerHTML = (views[activeTab] || dashboardView)();
  updateCountdowns();
}

/* ----------------------------------------------------------------- dashboard */

function dashboardView() {
  const recommendations = scoreCandidates(state);
  const top = recommendations[0];
  const plan = buildPlan(state);
  const nextStep = plan.find((step) => step.status === 'next');
  const hq = state.profile.hqLevel || levelOf(state, 'Headquarters');
  const cores = ['Barracks', 'Garage', 'Range', 'Research Lab']
    .map((name) => ({ name, level: levelOf(state, name), ok: levelOf(state, name) >= hq - 1 }));
  const readyCores = cores.filter((core) => core.ok).length;
  const event = nextEventFor(state);

  return `
    <section class="view">
      ${top ? topRecommendationCard(top, recommendations) : emptyCard('No recommendations yet. Add buildings, research or heroes first.')}

      <div class="grid two">
        <article class="card">
          <div class="row"><h3>Headquarters ${hq} → ${hq + 1}</h3><span class="pill ${readyCores === cores.length ? 'ok' : 'warn'}">${readyCores}/${cores.length} ready</span></div>
          <p class="muted">Core buildings need level ${hq - 1} before the Headquarters push.</p>
          ${cores.map((core) => `
            <div class="row">
              <span>${esc(core.name)}</span>
              <span class="${core.ok ? 'ok' : 'warn'}">Lv ${core.level} ${core.ok ? '✓' : ''}</span>
            </div>`).join('')}
          <div class="progress"><span style="width:${(readyCores / cores.length) * 100}%"></span></div>
          <button class="btn ghost small" data-action="go-tab" data-tab="planner">Open planner</button>
        </article>

        <article class="card">
          <h3>Timers</h3>
          <div class="row"><span>Shield expires</span><strong class="countdown" data-countdown="${state.profile.shieldUntil || 0}">—</strong></div>
          <div class="row"><span>Daily reset</span><strong class="countdown" data-countdown="${nextDailyReset()}">—</strong></div>
          ${event ? `<div class="row"><span>${esc(event.name)} ends</span><strong class="countdown" data-countdown="${Date.parse(event.end)}">—</strong></div>` : ''}
          <div class="row"><span>Construction</span><span>${queueSummary('Construction')}</span></div>
          <div class="row"><span>Research</span><span>${queueSummary('Research')}</span></div>
          <div class="row"><span>Training</span><span>${queueSummary('Training')}</span></div>
        </article>
      </div>

      ${nextStep ? `
      <article class="card">
        <h3>Pinned plan · ${esc(planLabel())}</h3>
        <div class="row">
          <div>
            <strong>${esc(nextStep.title)}</strong>
            <div class="muted">${esc(nextStep.note || '')}</div>
          </div>
          <button class="btn small" data-action="complete-step" data-kind="${esc(nextStep.payload.kind)}" data-name="${esc(nextStep.payload.name)}" data-target="${nextStep.payload.targetLevel}" data-subtype="${esc(nextStep.payload.subtype || '')}" data-hero="${esc(nextStep.payload.heroId || '')}">Mark done</button>
        </div>
        <div class="pill-row">${costPills(nextStep.cost)}</div>
      </article>` : ''}

      <article class="card">
        <h3>Resources vs next recommendation</h3>
        ${top ? resourceVsNeed(top.cost) : '<p class="muted">No recommendation to compare against yet.</p>'}
      </article>

      <div class="grid two">
        <article class="card">
          <h3>Queues <button class="btn ghost small" data-action="go-tab" data-tab="resources">Edit</button></h3>
          ${state.queues.length ? state.queues.map((queue) => `
            <div class="row">
              <span>${esc(queue.type)} <small>${queue.used}/${queue.capacity}</small></span>
              <span class="${Number(queue.busyUntil) > Date.now() ? 'warn' : 'ok'}">${Number(queue.busyUntil) > Date.now() ? `<span class="countdown" data-countdown="${queue.busyUntil}">—</span>` : 'Idle'}</span>
            </div>`).join('') : '<p class="muted">No queues added.</p>'}
        </article>

        <article class="card">
          <h3>Events <button class="btn ghost small" data-action="go-tab" data-tab="events">Open</button></h3>
          ${state.events.length ? state.events.slice(0, 3).map((item) => `
            <div class="row">
              <span>${esc(item.name)}</span>
              <span class="countdown" data-countdown="${Date.parse(item.end)}">—</span>
            </div>`).join('') : '<p class="muted">No events entered yet.</p>'}
        </article>
      </div>
    </section>`;
}

function topRecommendationCard(top, recommendations) {
  return `
    <article class="card top-rec">
      <div class="eyebrow">Top recommendation · ${top.score}/100 · ${esc(goalLabel())}</div>
      <div class="rec-head">
        <h2>${esc(top.title)}</h2>
        <div class="score">${Math.round(top.score)}<small>SCORE</small></div>
      </div>
      <p>${esc(top.why)}</p>
      <div class="pill-row">${costPills(top.cost)}${confidencePill(top.confidence)}</div>
      ${top.prerequisites.length ? `<p class="warn-text">Needs first: ${top.prerequisites.map(esc).join(' • ')}</p>` : ''}
      <p class="muted">Save instead: ${esc(top.saveInstead)}</p>
      <div class="btn-row">
        <button class="btn primary" data-action="go-tab" data-tab="recommendations">See all ${recommendations.length}</button>
        <button class="btn ghost" data-action="edit-cost" data-id="${esc(top.id)}">Edit cost</button>
      </div>
      ${factorBars(top.factors)}
    </article>`;
}

function resourceVsNeed(cost) {
  if (!cost.known) {
    return '<p class="warn-text">This recommendation has no cost yet. Tap “Edit cost” and enter what your game shows.</p>';
  }
  return RESOURCE_META.filter((resource) => resource.key !== 'stamina').map((resource) => {
    const need = Number(cost[resource.key]) || 0;
    if (need <= 0) return '';
    const have = Number(state.resources[resource.key]) || 0;
    const percent = clamp((have / need) * 100, 0, 100);
    const shortfall = Math.max(0, need - have);
    return `
      <div class="row">
        <span>${resource.icon} ${esc(resource.label)}</span>
        <span>${shortNum(have)} / ${shortNum(need)} ${shortfall > 0 ? `<span class="danger">· short ${shortNum(shortfall)}</span>` : '<span class="ok">· ready</span>'}</span>
      </div>
      <div class="progress"><span style="width:${percent}%"></span></div>`;
  }).join('');
}

/* ------------------------------------------------------------- recommendations */

function recommendationsView() {
  const recommendations = scoreCandidates(state);
  return `
    <section class="view">
      <div class="view-head">
        <h2>What should I do next?</h2>
        <p>Ranked for <strong>${esc(goalLabel())}</strong> using progress, efficiency, prerequisites, event timing and opportunity cost. Every score can be inspected.</p>
      </div>
      ${recommendations.length ? `<div class="list">${recommendations.slice(0, 12).map(recommendationCard).join('')}</div>`
        : emptyCard('No recommendation inputs yet. Add a building, research or hero under Resources or Heroes.')}
    </section>`;
}

function recommendationCard(rec, index) {
  return `
    <article class="card rec-card">
      <div class="rec-head">
        <div style="display:flex;gap:10px;align-items:flex-start">
          <span class="rank">${index + 1}</span>
          <div>
            <h3 style="margin:0">${esc(rec.title)}</h3>
            <div class="muted">${esc(rec.category)} · ${esc(rec.benefit)}</div>
          </div>
        </div>
        <div class="score">${Math.round(rec.score)}<small>SCORE</small></div>
      </div>
      <div class="pill-row">${costPills(rec.cost)}${confidencePill(rec.confidence)}</div>
      ${rec.prerequisites.length ? `<p class="warn-text">Needs first: ${rec.prerequisites.map(esc).join(' • ')}</p>` : ''}
      <p class="muted">${esc(rec.why)}</p>
      <p class="muted">Save instead: ${esc(rec.saveInstead)}</p>
      <div class="btn-row">
        <button class="btn ghost small" data-action="edit-cost" data-id="${esc(rec.id)}">Edit cost</button>
      </div>
      ${factorBars(rec.factors)}
    </article>`;
}

function costPills(cost) {
  if (!cost || cost.known === false) return '<span class="pill danger">Cost unknown — edit</span>';
  const pills = [];
  if (cost.food) pills.push(`<span class="pill">🌾 ${shortNum(cost.food)}</span>`);
  if (cost.wood) pills.push(`<span class="pill">🪵 ${shortNum(cost.wood)}</span>`);
  if (cost.steel) pills.push(`<span class="pill">⚙️ ${shortNum(cost.steel)}</span>`);
  if (cost.gasoline) pills.push(`<span class="pill">⛽ ${shortNum(cost.gasoline)}</span>`);
  if (cost.gems) pills.push(`<span class="pill">💎 ${shortNum(cost.gems)}</span>`);
  if (cost.xp) pills.push(`<span class="pill">XP ${shortNum(cost.xp)}</span>`);
  if (cost.medals) pills.push(`<span class="pill">Medals ${shortNum(cost.medals)}</span>`);
  if (cost.fragments) pills.push(`<span class="pill">Fragments ${shortNum(cost.fragments)}</span>`);
  if (cost.minutes) pills.push(`<span class="pill">⏱ ${fmtMinutes(cost.minutes)}</span>`);
  if (cost.source === 'demo') pills.push('<span class="pill demo">Demo estimate</span>');
  if (cost.source === 'user') pills.push('<span class="pill ok">Your value</span>');
  return pills.join('') || '<span class="pill">No resource cost</span>';
}

function factorBars(factors) {
  return `
    <details class="factors">
      <summary>Why this score</summary>
      ${Object.entries(factors).map(([key, value]) => `
        <div class="factor">
          <span>${esc(FACTOR_LABELS[key] || key)}</span>
          <div class="bar"><i style="width:${Math.round(value * 100)}%"></i></div>
          <b>${Math.round(value * 100)}</b>
        </div>`).join('')}
    </details>`;
}

/* -------------------------------------------------------------------- planner */

function planLabel() {
  return PINNED_GOALS.find((goal) => goal.id === (state.profile.pinnedGoal || 'hq'))?.label || 'Next Headquarters level';
}

function plannerView() {
  const plan = buildPlan(state);
  const pin = state.profile.pinnedGoal || 'hq';
  const done = plan.filter((step) => step.status === 'done').length;
  const pinned = PINNED_GOALS.find((goal) => goal.id === pin);

  return `
    <section class="view">
      <div class="view-head">
        <h2>Upgrade planner</h2>
        <p>Pin a long-term goal and the planner turns it into an ordered step list with costs and prerequisites.</p>
      </div>

      <div class="chips">
        ${PINNED_GOALS.map((goal) => `
          <button class="chip ${goal.id === pin ? 'active' : ''}" data-action="pin-goal" data-id="${goal.id}">${esc(goal.label)}</button>`).join('')}
      </div>

      <article class="card">
        <div class="row">
          <div>
            <h3 style="margin:0">${esc(pinned?.label || planLabel())}</h3>
            <div class="muted">${esc(pinned?.blurb || '')}</div>
          </div>
          <span class="pill ${done === plan.length && plan.length ? 'ok' : ''}">${done}/${plan.length} complete</span>
        </div>
        <div class="progress"><span style="width:${plan.length ? (done / plan.length) * 100 : 0}%"></span></div>
        ${plan.length ? `<ol class="steps">${plan.map(stepCard).join('')}</ol>` : emptyState('No steps generated for this goal yet. Add buildings, research or heroes first.')}
      </article>

      <details class="card subtle">
        <summary>Planner assumptions (editable in rules.js)</summary>
        <ul>${PLANNER_ASSUMPTIONS.map((item) => `<li class="muted">${esc(item)}</li>`).join('')}</ul>
      </details>
    </section>`;
}

function stepCard(step) {
  const status = step.status || 'locked';
  const symbol = status === 'done' ? '✓' : status === 'next' ? '▶' : status === 'info' ? 'ℹ' : '·';
  const canComplete = ['building', 'research', 'hero'].includes(step.payload.kind) && status === 'next';
  return `
    <li class="step ${status}">
      <span class="dot">${symbol}</span>
      <div>
        <strong>${esc(step.title)}</strong>
        <div class="step-meta">${esc(step.category)} · ${costSummaryText(step.cost)}</div>
        ${step.prerequisites.length ? `<div class="step-meta warn">Needs: ${esc(step.prerequisites.join(' • '))}</div>` : ''}
        ${step.note ? `<div class="step-note">${esc(step.note)}</div>` : ''}
      </div>
      ${canComplete ? `<button class="btn small" data-action="complete-step" data-kind="${esc(step.payload.kind)}" data-name="${esc(step.payload.name)}" data-target="${step.payload.targetLevel}" data-subtype="${esc(step.payload.subtype || '')}" data-hero="${esc(step.payload.heroId || '')}">Mark done</button>` : ''}
    </li>`;
}

function costSummaryText(cost) {
  if (!cost || cost.known === false) return 'cost unknown';
  const parts = [];
  if (cost.food) parts.push(`${shortNum(cost.food)} food`);
  if (cost.wood) parts.push(`${shortNum(cost.wood)} wood`);
  if (cost.steel) parts.push(`${shortNum(cost.steel)} steel`);
  if (cost.gasoline) parts.push(`${shortNum(cost.gasoline)} gas`);
  if (cost.gems) parts.push(`${shortNum(cost.gems)} gems`);
  if (cost.xp) parts.push(`${shortNum(cost.xp)} XP`);
  if (cost.medals) parts.push(`${shortNum(cost.medals)} medals`);
  if (cost.minutes) parts.push(fmtMinutes(cost.minutes));
  if (cost.source === 'demo') parts.push('demo estimate');
  return parts.join(' · ') || 'no resource cost';
}

/* --------------------------------------------------------------------- heroes */

function heroesView() {
  const advice = heroAdvice(state);
  const selected = compareIds.map((id) => state.heroes.find((hero) => hero.id === id)).filter(Boolean);

  return `
    <section class="view">
      <div class="view-head">
        <h2>Hero advisor</h2>
        <p>Compare heroes and see where fragments, XP and medals go furthest for your goal.</p>
      </div>

      ${advice.top ? `
      <article class="card">
        <div class="eyebrow">Investment target for ${esc(goalLabel())}</div>
        <div class="row">
          <div>
            <h3 style="margin:0">${esc(advice.top.hero.name)}</h3>
            <div class="muted">${esc(advice.top.hero.rarity)} ${esc(advice.top.hero.troopType)} · ${esc(advice.top.hero.role)} · Lv ${advice.top.hero.level}</div>
          </div>
          <span class="score">${advice.top.score}<small>HERO SCORE</small></span>
        </div>
        <p class="muted">${esc(advice.materialPlan.experience)} ${esc(advice.materialPlan.medals)}</p>
        <p class="warning">${esc(advice.warning)}</p>
      </article>` : emptyCard('No heroes yet. Add your roster to get an investment order.')}

      <article class="card">
        <div class="row"><h3 style="margin:0">Roster</h3><button class="btn small" data-action="add-hero">Add hero</button></div>
        ${state.heroes.length ? state.heroes.map((hero) => heroRow(hero, advice.ranked.find((item) => item.hero.id === hero.id)?.score)).join('') : emptyState('No heroes saved. Add names, levels, rarity and troop type.')}
      </article>

      ${selected.length >= 2 ? comparisonCard(selected) : '<p class="muted">Tick two or three heroes above to compare them side by side.</p>'}
    </section>`;
}

function heroRow(hero, score) {
  const selected = compareIds.includes(hero.id);
  return `
    <div class="hero-card">
      <div>
        <div class="hero-name">${esc(hero.name)}</div>
        <div class="hero-sub">${esc(hero.rarity)} · ${esc(hero.troopType)} · ${esc(hero.role)} · Lv ${hero.level} · skills ${hero.skills.join('/')} · ${hero.fragments} frag</div>
      </div>
      <div class="hero-actions">
        <span class="pill">${score ?? 0}</span>
        <label class="checkline"><input type="checkbox" data-action="toggle-compare" data-id="${hero.id}" ${selected ? 'checked' : ''}> Compare</label>
        <button class="btn small ghost" data-action="edit-hero" data-id="${hero.id}">Edit</button>
        <button class="btn small danger" data-action="delete-hero" data-id="${hero.id}">Delete</button>
      </div>
    </div>`;
}

function comparisonCard(heroes) {
  const rows = [
    ['Troop type', (hero) => hero.troopType],
    ['Role', (hero) => hero.role],
    ['Level', (hero) => hero.level],
    ['Rarity', (hero) => hero.rarity],
    ['Skills', (hero) => hero.skills.join(' / ')],
    ['Fragments', (hero) => hero.fragments],
    ['PvE', (hero) => `${hero.pve}/10`],
    ['PvP', (hero) => `${hero.pvp}/10`],
    ['Gathering / support', (hero) => `${hero.utility}/10`]
  ];
  return `
    <article class="card">
      <h3>Comparison</h3>
      <div class="table-wrap">
        <table>
          <thead><tr><th>Attribute</th>${heroes.map((hero) => `<th>${esc(hero.name)}</th>`).join('')}</tr></thead>
          <tbody>
            ${rows.map(([label, value]) => `<tr><td>${esc(label)}</td>${heroes.map((hero) => `<td>${esc(value(hero))}</td>`).join('')}</tr>`).join('')}
          </tbody>
        </table>
      </div>
    </article>`;
}

/* ------------------------------------------------------------------ resources */

function resourcesView() {
  return `
    <section class="view">
      <div class="view-head">
        <h2>Resources & timers</h2>
        <p>Everything here is editable. Values are yours, not the game's.</p>
      </div>

      <div class="grid three">
        ${RESOURCE_META.map((resource) => `
          <article class="card">
            <div class="row"><h3 style="margin:0">${resource.icon} ${esc(resource.label)}</h3><button class="btn small ghost" data-action="edit-resource" data-key="${resource.key}">Edit</button></div>
            <div class="score" style="font-size:1.35rem">${resource.key === 'stamina' ? fmtNum(state.resources[resource.key]) : shortNum(state.resources[resource.key])}</div>
          </article>`).join('')}
      </div>

      <article class="card">
        <div class="row"><h3 style="margin:0">Speedups (minutes)</h3></div>
        <div class="grid two">
          ${SPEEDUP_META.map((speedup) => `
            <div class="row">
              <span>${esc(speedup.label)}</span>
              <span>${fmtNum(state.resources.speedups[speedup.key] ?? 0)} min <button class="btn small ghost" data-action="edit-speedup" data-key="${speedup.key}">Edit</button></span>
            </div>`).join('')}
        </div>
      </article>

      <article class="card">
        <div class="row"><h3 style="margin:0">Buildings</h3><button class="btn small" data-action="add-building">Add</button></div>
        <div class="table-wrap">
          <table>
            <thead><tr><th>Building</th><th>Level</th><th></th></tr></thead>
            <tbody>
              ${state.buildings.map((building) => `
                <tr>
                  <td>${esc(building.name)}</td>
                  <td>${building.level}</td>
                  <td>
                    <button class="btn small ghost" data-action="edit-building" data-id="${building.id}">Edit</button>
                    <button class="btn small danger" data-action="delete-building" data-id="${building.id}">Delete</button>
                  </td>
                </tr>`).join('')}
            </tbody>
          </table>
        </div>
        ${state.buildings.length ? '' : emptyState('No buildings yet. Add your Headquarters first.')}
      </article>

      <article class="card">
        <div class="row"><h3 style="margin:0">Research</h3><button class="btn small" data-action="add-research">Add</button></div>
        <div class="table-wrap">
          <table>
            <thead><tr><th>Research</th><th>Level</th><th></th></tr></thead>
            <tbody>
              ${state.research.map((research) => `
                <tr>
                  <td>${esc(research.name)}</td>
                  <td>${research.level}</td>
                  <td>
                    <button class="btn small ghost" data-action="edit-research" data-id="${research.id}">Edit</button>
                    <button class="btn small danger" data-action="delete-research" data-id="${research.id}">Delete</button>
                  </td>
                </tr>`).join('')}
            </tbody>
          </table>
        </div>
        ${state.research.length ? '' : emptyState('No research saved. Add the lines you are working on.')}
      </article>

      <article class="card">
        <div class="row"><h3 style="margin:0">Troops</h3><button class="btn small" data-action="add-troop">Add</button></div>
        <div class="table-wrap">
          <table>
            <thead><tr><th>Type</th><th>Tier</th><th>Count</th><th></th></tr></thead>
            <tbody>
              ${state.troops.map((troop) => `
                <tr>
                  <td>${esc(troop.type)}</td>
                  <td>T${troop.tier}</td>
                  <td>${fmtNum(troop.count)}</td>
                  <td>
                    <button class="btn small ghost" data-action="edit-troop" data-id="${troop.id}">Edit</button>
                    <button class="btn small danger" data-action="delete-troop" data-id="${troop.id}">Delete</button>
                  </td>
                </tr>`).join('')}
            </tbody>
          </table>
        </div>
        ${state.troops.length ? '' : emptyState('No troop counts yet. Add what you actually have.')}
      </article>

      <article class="card">
        <div class="row"><h3 style="margin:0">Queues</h3><button class="btn small" data-action="add-queue">Add</button></div>
        ${state.queues.length ? state.queues.map((queue) => `
          <div class="row">
            <div>
              <strong>${esc(queue.type)}</strong>
              <div class="muted">${queue.used}/${queue.capacity} used${queue.note ? ` · ${esc(queue.note)}` : ''}</div>
            </div>
            <div style="display:flex;align-items:center;gap:8px">
              <span class="${Number(queue.busyUntil) > Date.now() ? 'warn' : 'ok'}">${Number(queue.busyUntil) > Date.now() ? `<span class="countdown" data-countdown="${queue.busyUntil}">—</span>` : 'Idle'}</span>
              <button class="btn small ghost" data-action="edit-queue" data-id="${queue.id}">Edit</button>
            </div>
          </div>`).join('') : emptyState('No queue status yet. Add one per queue type.')}
      </article>

      <article class="card">
        <h3>Shield</h3>
        <div class="row"><span>Expires</span><strong class="countdown" data-countdown="${state.profile.shieldUntil || 0}">—</strong></div>
        <div class="row"><span>Local time</span><span>${state.profile.shieldUntil ? new Date(state.profile.shieldUntil).toLocaleString() : 'not set'}</span></div>
        <button class="btn ghost small" data-action="edit-shield">Edit shield</button>
      </article>
    </section>`;
}

/* --------------------------------------------------------------------- events */

function eventsView() {
  return `
    <section class="view">
      <div class="view-head">
        <h2>Event planner</h2>
        <p>Events are yours: enter the dates and tick what the event actually scores. The app never invents event rules.</p>
      </div>
      <div class="btn-row"><button class="btn primary" data-action="add-event">Add event</button></div>
      ${state.events.length ? state.events.map(eventCard).join('') : emptyCard('No events yet. Add the next event you care about.')}
    </section>`;
}

function eventCard(event) {
  const now = Date.now();
  const start = Date.parse(event.start);
  const end = Date.parse(event.end);
  const active = Number.isFinite(start) && Number.isFinite(end) && now >= start && now <= end;
  const upcoming = Number.isFinite(start) && start > now;
  const advice = eventAdvice(state, event);
  return `
    <article class="card event-card ${active ? 'active' : upcoming ? 'upcoming' : ''}">
      <div class="row">
        <div>
          <h3 style="margin:0">${esc(event.name)}</h3>
          <div class="muted">${esc(event.start)} → ${esc(event.end)} · ${active ? 'active now' : upcoming ? 'upcoming' : 'ended'}</div>
        </div>
        <div style="display:flex;gap:6px">
          <button class="btn small ghost" data-action="edit-event" data-id="${event.id}">Edit</button>
          <button class="btn small danger" data-action="delete-event" data-id="${event.id}">Delete</button>
        </div>
      </div>
      <div class="pill-row">
        ${(event.tags || []).map((tag) => `<span class="pill">${esc(EVENT_TAGS.find((item) => item.id === tag)?.label || tag)}</span>`).join('')}
        ${active ? `<span class="pill ok"><span class="countdown" data-countdown="${end}">—</span> left</span>` : upcoming ? `<span class="pill warn">starts in <span class="countdown" data-countdown="${start}">—</span></span>` : ''}
      </div>
      ${event.rules ? `<p class="muted">${esc(event.rules)}</p>` : '<p class="muted">No scoring rules entered.</p>'}
      <div class="event-advice">
        <h4 style="margin:6px 0 4px">Spend / act</h4>
        <ul>${advice.spend.map((item) => `<li>${esc(item)}</li>`).join('')}</ul>
        <h4 style="margin:6px 0 4px">Save</h4>
        <ul>${advice.save.map((item) => `<li>${esc(item)}</li>`).join('')}</ul>
      </div>
    </article>`;
}

/* ------------------------------------------------------------------- settings */

function settingsView() {
  const weights = state.weights || DEFAULT_WEIGHTS[state.profile.goal] || DEFAULT_WEIGHTS.balanced;
  return `
    <section class="view">
      <div class="view-head">
        <h2>Settings</h2>
        <p>Profile, scoring weights, screenshot import and your local data.</p>
      </div>

      <article class="card">
        <h3>Player profile</h3>
        <form data-form="profile">
          <div class="inline-fields">
            <div class="field"><label>Commander name</label><input name="commander" value="${esc(state.profile.commander)}" maxlength="40"></div>
            <div class="field"><label>Headquarters level</label><input name="hqLevel" type="number" min="1" max="40" value="${state.profile.hqLevel}"></div>
            <div class="field"><label>Goal</label><select name="goal">${GOALS.map((goal) => `<option value="${goal.id}" ${goal.id === state.profile.goal ? 'selected' : ''}>${esc(goal.label)}</option>`).join('')}</select></div>
            <div class="field"><label>Pinned long-term goal</label><select name="pinnedGoal">${PINNED_GOALS.map((goal) => `<option value="${goal.id}" ${goal.id === state.profile.pinnedGoal ? 'selected' : ''}>${esc(goal.label)}</option>`).join('')}</select></div>
            <div class="field"><label>Shield expires</label><input name="shieldUntil" type="datetime-local" value="${toLocalInput(state.profile.shieldUntil)}"></div>
            <div class="field"><label>Daily reset (UTC hour)</label><input name="dailyResetUtcHour" type="number" min="0" max="23" value="${state.profile.dailyResetUtcHour ?? 0}"></div>
          </div>
          <div class="field"><label>Notes</label><textarea name="notes" maxlength="400">${esc(state.profile.notes || '')}</textarea></div>
          <button class="btn primary" type="submit">Save profile</button>
        </form>
      </article>

      <article class="card">
        <h3>Scoring weights</h3>
        <p class="muted">Higher weight means the factor matters more for <strong>${esc(goalLabel())}</strong>. 0 ignores it.</p>
        <form data-form="weights">
          <div class="inline-fields">
            ${Object.keys(FACTOR_LABELS).map((key) => `
              <div class="field">
                <label>${esc(FACTOR_LABELS[key])}</label>
                <input name="${key}" type="number" min="0" max="3" step="0.1" value="${Number(weights[key] ?? 1).toFixed(1)}">
              </div>`).join('')}
          </div>
          <div class="btn-row">
            <button class="btn primary" type="submit">Save weights</button>
            <button class="btn ghost" type="button" data-action="reset-weights">Reset to defaults</button>
          </div>
        </form>
      </article>

      <article class="card">
        <h3>Import a screenshot</h3>
        <p class="muted">Automatic OCR is not enabled in this MVP. Load a screenshot, type the values you can read, then confirm them. The image never leaves this browser and is not saved.</p>
        <input type="file" id="screenshot-file" accept="image/*" aria-label="Screenshot file">
        ${screenshotPreview ? `
          <img class="screenshot-preview" src="${screenshotPreview}" alt="Uploaded game screenshot preview">
          <form data-form="screenshot">
            <div class="inline-fields">
              ${RESOURCE_META.map((resource) => `
                <div class="field">
                  <label>${resource.icon} ${esc(resource.label)}</label>
                  <input name="${resource.key}" type="number" min="0" value="${state.resources[resource.key] ?? 0}" inputmode="numeric">
                </div>`).join('')}
            </div>
            <label class="checkline"><input type="checkbox" name="confirm" required> I checked these values against the screenshot.</label>
            <div class="btn-row">
              <button class="btn primary" type="submit">Apply confirmed values</button>
              <button class="btn ghost" type="button" data-action="clear-screenshot">Remove image</button>
            </div>
          </form>` : ''}
      </article>

      <article class="card">
        <h3>Data</h3>
        <p class="muted">Everything is stored in this browser only. Export before clearing.</p>
        <div class="btn-row">
          <button class="btn ghost" data-action="export-data">Export data</button>
          <button class="btn ghost" data-action="import-data">Import data</button>
          <input type="file" id="import-file" accept="application/json" class="sr-only">
          <button class="btn ghost" data-action="reset-demo">Reset demo data</button>
          <button class="btn danger" data-action="clear-all">Clear all data</button>
        </div>
        <p class="muted" style="margin-top:10px">Last saved: ${state.lastSaved ? new Date(state.lastSaved).toLocaleString() : 'not yet'}</p>
      </article>

      <article class="card subtle">
        <h3>About</h3>
        <p class="muted">${esc('This is an unofficial planning tool. It does not control the game or guarantee optimal results.')}</p>
        <p class="muted">Doomsday Commander is read-only: no accounts, no uploads, no automation, no game interaction. Sample values are demo estimates and are labelled; replace them with your own.</p>
      </article>
    </section>`;
}

/* --------------------------------------------------------------------- modals */

function openModal({ title, body, submitLabel = 'Save', onSubmit }) {
  const root = document.getElementById('modal-root');
  root.innerHTML = `
    <div class="modal-backdrop">
      <div class="modal" role="dialog" aria-modal="true" aria-label="${esc(title)}">
        <header>
          <h3>${esc(title)}</h3>
          <button type="button" class="icon-btn" data-modal-close aria-label="Close">✕</button>
        </header>
        <form id="modal-form">
          ${body}
          <footer>
            <button type="button" class="btn ghost" data-modal-close>Cancel</button>
            <button type="submit" class="btn primary">${esc(submitLabel)}</button>
          </footer>
        </form>
      </div>
    </div>`;
  root.querySelectorAll('[data-modal-close]').forEach((button) => { button.onclick = closeModal; });
  const form = root.querySelector('#modal-form');
  form.addEventListener('submit', (event) => {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(form).entries());
    const result = onSubmit(data, form);
    if (result !== false) closeModal();
  });
  root.querySelector('input, select, textarea')?.focus();
}

function closeModal() {
  document.getElementById('modal-root').innerHTML = '';
}

function field(label, name, options = {}) {
  const { type = 'text', value = '', min, max, step, hint, placeholder, required = false } = options;
  const attrs = [
    `name="${esc(name)}"`, `type="${esc(type)}"`, `value="${esc(value)}"`
  ];
  if (min !== undefined) attrs.push(`min="${min}"`);
  if (max !== undefined) attrs.push(`max="${max}"`);
  if (step !== undefined) attrs.push(`step="${step}"`);
  if (placeholder) attrs.push(`placeholder="${esc(placeholder)}"`);
  if (required) attrs.push('required');
  return `<div class="field"><label>${esc(label)}</label><input ${attrs.join(' ')}>${hint ? `<div class="hint">${esc(hint)}</div>` : ''}</div>`;
}

function openResourceModal(key) {
  const meta = RESOURCE_META.find((resource) => resource.key === key);
  if (!meta) return;
  openModal({
    title: `Edit ${meta.label}`,
    body: field(meta.label, 'value', { type: 'number', min: 0, value: state.resources[key] ?? 0 }),
    onSubmit: (data) => {
      state.resources[key] = Math.max(0, Math.round(num(data.value)));
      commit(`${meta.label} updated`);
    }
  });
}

function openSpeedupModal(key) {
  const meta = SPEEDUP_META.find((speedup) => speedup.key === key);
  if (!meta) return;
  openModal({
    title: `Edit ${meta.label} speedups`,
    body: field('Minutes', 'value', { type: 'number', min: 0, value: state.resources.speedups[key] ?? 0, hint: '1 day = 1440 minutes.' }),
    onSubmit: (data) => {
      state.resources.speedups[key] = Math.max(0, Math.round(num(data.value)));
      commit(`${meta.label} speedups updated`);
    }
  });
}

function openBuildingModal(id) {
  const item = id ? state.buildings.find((building) => building.id === id) : null;
  openModal({
    title: item ? 'Edit building' : 'Add building',
    body: `
      <div class="field"><label>Building</label><select name="name">${BUILDING_NAMES.map((name) => `<option ${item?.name === name ? 'selected' : ''}>${esc(name)}</option>`).join('')}</select></div>
      ${field('Level', 'level', { type: 'number', min: 1, max: 40, value: item?.level ?? 20 })}`,
    onSubmit: (data) => {
      const level = clamp(num(data.level, 1), 1, 40);
      if (item) {
        item.name = data.name;
        item.level = level;
      } else {
        state.buildings.push({ id: uid('b'), name: data.name, level });
      }
      commit('Building saved');
    }
  });
}

function openResearchModal(id) {
  const item = id ? state.research.find((research) => research.id === id) : null;
  openModal({
    title: item ? 'Edit research' : 'Add research',
    body: `
      <div class="field"><label>Research line</label><select name="name">${RESEARCH_NAMES.map((name) => `<option ${item?.name === name ? 'selected' : ''}>${esc(name)}</option>`).join('')}</select></div>
      ${field('Level', 'level', { type: 'number', min: 1, max: 40, value: item?.level ?? 15 })}`,
    onSubmit: (data) => {
      const level = clamp(num(data.level, 1), 1, 40);
      if (item) {
        item.name = data.name;
        item.level = level;
      } else {
        state.research.push({ id: uid('r'), name: data.name, level });
      }
      commit('Research saved');
    }
  });
}

function openHeroModal(id) {
  const item = id ? state.heroes.find((hero) => hero.id === id) : null;
  openModal({
    title: item ? 'Edit hero' : 'Add hero',
    body: `
      ${field('Name', 'name', { value: item?.name ?? '', required: true })}
      <div class="inline-fields">
        <div class="field"><label>Level</label><input name="level" type="number" min="1" max="100" value="${item?.level ?? 50}"></div>
        <div class="field"><label>Stars</label><input name="stars" type="number" min="0" max="10" value="${item?.stars ?? 3}"></div>
        <div class="field"><label>Rarity</label><select name="rarity">${HERO_RARITIES.map((rarity) => `<option ${item?.rarity === rarity ? 'selected' : ''}>${esc(rarity)}</option>`).join('')}</select></div>
        <div class="field"><label>Troop type</label><select name="troopType">${TROOP_TYPES.map((type) => `<option ${item?.troopType === type ? 'selected' : ''}>${esc(type)}</option>`).join('')}</select></div>
        <div class="field"><label>Role</label><select name="role">${HERO_ROLES.map((role) => `<option ${item?.role === role ? 'selected' : ''}>${esc(role)}</option>`).join('')}</select></div>
        <div class="field"><label>Fragments</label><input name="fragments" type="number" min="0" value="${item?.fragments ?? 0}"></div>
      </div>
      ${field('Skill levels (comma separated, 5 values)', 'skills', { value: (item?.skills ?? [1, 1, 1, 1, 1]).join(', '), hint: 'Example: 5, 5, 4, 4, 3' })}
      <div class="inline-fields">
        ${field('PvE rating (1–10)', 'pve', { type: 'number', min: 1, max: 10, value: item?.pve ?? 5 })}
        ${field('PvP rating (1–10)', 'pvp', { type: 'number', min: 1, max: 10, value: item?.pvp ?? 5 })}
        ${field('Gathering / support (1–10)', 'utility', { type: 'number', min: 1, max: 10, value: item?.utility ?? 5 })}
      </div>`,
    onSubmit: (data) => {
      const name = String(data.name || '').trim();
      if (!name) { toast('Enter a hero name.'); return false; }
      const skills = String(data.skills || '').split(',').map((value) => clamp(num(value), 0, 10));
      while (skills.length < 5) skills.push(0);
      const payload = {
        name,
        level: clamp(num(data.level, 1), 1, 100),
        stars: clamp(num(data.stars, 0), 0, 10),
        rarity: data.rarity,
        troopType: data.troopType,
        role: data.role,
        fragments: Math.max(0, Math.round(num(data.fragments))),
        skills: skills.slice(0, 5),
        pve: clamp(num(data.pve, 5), 1, 10),
        pvp: clamp(num(data.pvp, 5), 1, 10),
        utility: clamp(num(data.utility, 5), 1, 10)
      };
      if (item) Object.assign(item, payload);
      else state.heroes.push({ id: uid('h'), ...payload });
      commit('Hero saved');
    }
  });
}

function openTroopModal(id) {
  const item = id ? state.troops.find((troop) => troop.id === id) : null;
  openModal({
    title: item ? 'Edit troop stack' : 'Add troop stack',
    body: `
      <div class="field"><label>Type</label><select name="type">${TROOP_TYPES.map((type) => `<option ${item?.type === type ? 'selected' : ''}>${esc(type)}</option>`).join('')}</select></div>
      <div class="inline-fields">
        ${field('Tier (1–10)', 'tier', { type: 'number', min: 1, max: 10, value: item?.tier ?? 10 })}
        ${field('Count', 'count', { type: 'number', min: 0, value: item?.count ?? 100000 })}
      </div>`,
    onSubmit: (data) => {
      const payload = {
        type: data.type,
        tier: clamp(num(data.tier, 1), 1, 10),
        count: Math.max(0, Math.round(num(data.count)))
      };
      if (item) Object.assign(item, payload);
      else state.troops.push({ id: uid('t'), ...payload });
      commit('Troops saved');
    }
  });
}

function openQueueModal(id) {
  const item = id ? state.queues.find((queue) => queue.id === id) : null;
  openModal({
    title: item ? 'Edit queue' : 'Add queue',
    body: `
      <div class="field"><label>Queue</label><select name="type">${['Construction', 'Research', 'Training', 'Healing'].map((type) => `<option ${item?.type === type ? 'selected' : ''}>${esc(type)}</option>`).join('')}</select></div>
      <div class="inline-fields">
        ${field('Used slots', 'used', { type: 'number', min: 0, max: 10, value: item?.used ?? 0 })}
        ${field('Capacity', 'capacity', { type: 'number', min: 0, max: 10, value: item?.capacity ?? 1 })}
      </div>
      ${field('Busy until (leave blank if idle)', 'busyUntil', { type: 'datetime-local', value: item?.busyUntil ? toLocalInput(item.busyUntil) : '' })}
      ${field('Note', 'note', { value: item?.note ?? '' })}`,
    onSubmit: (data) => {
      if (num(data.used) > num(data.capacity)) {
        toast('Used slots cannot exceed capacity.');
        return false;
      }
      const payload = {
        type: data.type,
        used: clamp(num(data.used), 0, 10),
        capacity: clamp(num(data.capacity), 0, 10),
        busyUntil: data.busyUntil ? Date.parse(data.busyUntil) : 0,
        note: String(data.note || '').trim()
      };
      if (item) Object.assign(item, payload);
      else state.queues.push({ id: uid('q'), ...payload });
      commit('Queue saved');
    }
  });
}

function openEventModal(id) {
  const item = id ? state.events.find((event) => event.id === id) : null;
  const tagChecks = EVENT_TAGS.map((tag) => `
    <label class="checkline"><input type="checkbox" name="tags" value="${tag.id}" ${item?.tags?.includes(tag.id) ? 'checked' : ''}> ${esc(tag.label)}</label>`).join('');
  openModal({
    title: item ? 'Edit event' : 'Add event',
    body: `
      ${field('Event name', 'name', { value: item?.name ?? '', required: true })}
      <div class="inline-fields">
        ${field('Starts', 'start', { type: 'datetime-local', value: item?.start ?? '' })}
        ${field('Ends', 'end', { type: 'datetime-local', value: item?.end ?? '' })}
      </div>
      <div class="field"><label>What does this event score?</label>${tagChecks}</div>
      <div class="field"><label>Your scoring rules</label><textarea name="rules" maxlength="500" placeholder="Enter the event rules you read in game. The app does not invent them.">${esc(item?.rules ?? '')}</textarea></div>`,
    onSubmit: (data, form) => {
      const name = String(data.name || '').trim();
      if (!name) { toast('Enter an event name.'); return false; }
      if (!data.start || !data.end) { toast('Enter both dates.'); return false; }
      if (Date.parse(data.end) <= Date.parse(data.start)) { toast('The end must be after the start.'); return false; }
      const tags = Array.from(form.querySelectorAll('input[name="tags"]:checked')).map((input) => input.value);
      const payload = {
        name,
        start: data.start,
        end: data.end,
        tags,
        rules: String(data.rules || '').trim()
      };
      if (item) Object.assign(item, payload);
      else state.events.push({ id: uid('e'), ...payload });
      commit('Event saved');
    }
  });
}

function openCostModal(candidateId) {
  const recommendation = scoreCandidates(state).find((item) => item.id === candidateId);
  if (!recommendation) { toast('That recommendation changed — refresh and try again.'); return; }
  const cost = recommendation.cost;
  const key = cost.key;
  openModal({
    title: 'Edit cost',
    body: `
      <p class="muted">Edit the values your game shows for <strong>${esc(recommendation.title)}</strong>. Leave the demo estimate or enter your own.</p>
      <div class="inline-fields">
        ${field('Food', 'food', { type: 'number', min: 0, value: cost.food ?? 0 })}
        ${field('Wood', 'wood', { type: 'number', min: 0, value: cost.wood ?? 0 })}
        ${field('Steel', 'steel', { type: 'number', min: 0, value: cost.steel ?? 0 })}
        ${field('Gasoline', 'gasoline', { type: 'number', min: 0, value: cost.gasoline ?? 0 })}
        ${field('Gems', 'gems', { type: 'number', min: 0, value: cost.gems ?? 0 })}
        ${field('Minutes', 'minutes', { type: 'number', min: 0, value: cost.minutes ?? 0 })}
        ${field('Hero XP', 'xp', { type: 'number', min: 0, value: cost.xp ?? 0 })}
        ${field('Medals', 'medals', { type: 'number', min: 0, value: cost.medals ?? 0 })}
      </div>
      <label class="checkline"><input type="checkbox" name="unknown" ${cost.known === false ? 'checked' : ''}> Cost unknown in the game</label>`,
    onSubmit: (data) => {
      if (data.unknown) {
        state.costs[key] = { known: false };
      } else {
        state.costs[key] = {
          food: Math.max(0, num(data.food)),
          wood: Math.max(0, num(data.wood)),
          steel: Math.max(0, num(data.steel)),
          gasoline: Math.max(0, num(data.gasoline)),
          gems: Math.max(0, num(data.gems)),
          minutes: Math.max(0, num(data.minutes)),
          xp: Math.max(0, num(data.xp)),
          medals: Math.max(0, num(data.medals)),
          fragments: 0,
          known: true
        };
      }
      commit('Cost saved');
    }
  });
}

/* --------------------------------------------------------------------- export */

function exportData() {
  const blob = new Blob([JSON.stringify(state, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = `doomsday-commander-${new Date().toISOString().slice(0, 10)}.json`;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
  toast('Data exported');
}

function blankState() {
  const blank = createDemoState();
  blank.profile.commander = 'Commander';
  blank.profile.notes = '';
  blank.profile.shieldUntil = 0;
  blank.profile.hqLevel = 1;
  blank.buildings = [{ id: 'b-hq', name: 'Headquarters', level: 1 }];
  blank.research = [];
  blank.heroes = [];
  blank.troops = [];
  blank.resources = { food: 0, wood: 0, steel: 0, gasoline: 0, gems: 0, stamina: 0, speedups: { construction: 0, research: 0, training: 0, healing: 0 } };
  blank.queues = [];
  blank.events = [];
  blank.costs = {};
  blank.weights = null;
  return blank;
}

/* ------------------------------------------------------------------- handlers */

tabs.addEventListener('click', (event) => {
  const button = event.target.closest('button[data-tab]');
  if (!button) return;
  activeTab = button.dataset.tab;
  render();
  window.scrollTo({ top: 0, behavior: 'smooth' });
});

document.addEventListener('click', (event) => {
  const element = event.target.closest('[data-action]');
  if (!element) return;
  const action = element.dataset.action;

  switch (action) {
    case 'go-tab':
      activeTab = element.dataset.tab;
      render();
      window.scrollTo({ top: 0, behavior: 'smooth' });
      break;
    case 'edit-resource':
      openResourceModal(element.dataset.key);
      break;
    case 'edit-speedup':
      openSpeedupModal(element.dataset.key);
      break;
    case 'add-building':
      openBuildingModal();
      break;
    case 'edit-building':
      openBuildingModal(element.dataset.id);
      break;
    case 'delete-building':
      if (confirm('Delete this building?')) {
        state.buildings = state.buildings.filter((building) => building.id !== element.dataset.id);
        commit('Building deleted');
      }
      break;
    case 'add-research':
      openResearchModal();
      break;
    case 'edit-research':
      openResearchModal(element.dataset.id);
      break;
    case 'delete-research':
      if (confirm('Delete this research line?')) {
        state.research = state.research.filter((research) => research.id !== element.dataset.id);
        commit('Research deleted');
      }
      break;
    case 'add-hero':
      openHeroModal();
      break;
    case 'edit-hero':
      openHeroModal(element.dataset.id);
      break;
    case 'delete-hero':
      if (confirm('Delete this hero?')) {
        state.heroes = state.heroes.filter((hero) => hero.id !== element.dataset.id);
        compareIds = compareIds.filter((id) => id !== element.dataset.id);
        commit('Hero deleted');
      }
      break;
    case 'toggle-compare': {
      const id = element.dataset.id;
      if (compareIds.includes(id)) compareIds = compareIds.filter((item) => item !== id);
      else {
        compareIds.push(id);
        if (compareIds.length > 3) compareIds = compareIds.slice(1);
      }
      render();
      break;
    }
    case 'add-troop':
      openTroopModal();
      break;
    case 'edit-troop':
      openTroopModal(element.dataset.id);
      break;
    case 'delete-troop':
      if (confirm('Delete this troop stack?')) {
        state.troops = state.troops.filter((troop) => troop.id !== element.dataset.id);
        commit('Troop stack deleted');
      }
      break;
    case 'add-queue':
      openQueueModal();
      break;
    case 'edit-queue':
      openQueueModal(element.dataset.id);
      break;
    case 'edit-shield': {
      openModal({
        title: 'Shield expiry',
        body: field('Expires at', 'value', { type: 'datetime-local', value: toLocalInput(state.profile.shieldUntil) }),
        onSubmit: (data) => {
          state.profile.shieldUntil = data.value ? Date.parse(data.value) : 0;
          commit('Shield saved');
        }
      });
      break;
    }
    case 'add-event':
      openEventModal();
      break;
    case 'edit-event':
      openEventModal(element.dataset.id);
      break;
    case 'delete-event':
      if (confirm('Delete this event?')) {
        state.events = state.events.filter((event) => event.id !== element.dataset.id);
        commit('Event deleted');
      }
      break;
    case 'pin-goal':
      state.profile.pinnedGoal = element.dataset.id;
      commit('Goal pinned');
      break;
    case 'complete-step':
      completeStep(element.dataset);
      break;
    case 'edit-cost':
      openCostModal(element.dataset.id);
      break;
    case 'reset-weights':
      state.weights = null;
      commit('Weights reset to defaults');
      break;
    case 'export-data':
      exportData();
      break;
    case 'import-data':
      document.getElementById('import-file')?.click();
      break;
    case 'reset-demo':
      if (confirm('Replace everything with the sample profile?')) {
        state = createDemoState();
        compareIds = [];
        screenshotPreview = null;
        commit('Demo data restored');
      }
      break;
    case 'clear-all':
      if (confirm('Delete every value in this browser? Export first if you need a copy.')) {
        state = blankState();
        compareIds = [];
        screenshotPreview = null;
        commit('All data cleared');
      }
      break;
    case 'clear-screenshot':
      screenshotPreview = null;
      render();
      break;
    default:
      break;
  }
});

document.addEventListener('submit', (event) => {
  const form = event.target.closest('form[data-form]');
  if (!form) return;
  event.preventDefault();
  const data = new FormData(form);

  if (form.dataset.form === 'profile') {
    state.profile.commander = String(data.get('commander') || 'Commander').slice(0, 40);
    state.profile.hqLevel = clamp(num(data.get('hqLevel'), 1), 1, 40);
    state.profile.goal = GOALS.some((goal) => goal.id === data.get('goal')) ? data.get('goal') : 'balanced';
    state.profile.pinnedGoal = PINNED_GOALS.some((goal) => goal.id === data.get('pinnedGoal')) ? data.get('pinnedGoal') : 'hq';
    state.profile.shieldUntil = data.get('shieldUntil') ? Date.parse(data.get('shieldUntil')) : 0;
    state.profile.dailyResetUtcHour = clamp(num(data.get('dailyResetUtcHour'), 0), 0, 23);
    state.profile.notes = String(data.get('notes') || '').slice(0, 400);
    const hqBuilding = state.buildings.find((building) => building.name === 'Headquarters');
    if (hqBuilding) hqBuilding.level = state.profile.hqLevel;
    commit('Profile saved');
    return;
  }

  if (form.dataset.form === 'weights') {
    const weights = {};
    Object.keys(FACTOR_LABELS).forEach((key) => {
      weights[key] = clamp(num(data.get(key), 1), 0, 3);
    });
    state.weights = weights;
    commit('Scoring weights saved');
    return;
  }

  if (form.dataset.form === 'screenshot') {
    if (!data.get('confirm')) {
      toast('Tick the confirmation box first.');
      return;
    }
    RESOURCE_META.forEach((resource) => {
      const value = data.get(resource.key);
      if (value !== null && value !== '') state.resources[resource.key] = Math.max(0, Math.round(num(value)));
    });
    screenshotPreview = null;
    commit('Confirmed values applied');
  }
});

document.addEventListener('change', (event) => {
  const target = event.target;

  if (target.id === 'screenshot-file' && target.files?.[0]) {
    const file = target.files[0];
    if (file.size > 12 * 1024 * 1024) {
      toast('That image is larger than 12 MB.');
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      screenshotPreview = reader.result;
      render();
      toast('Screenshot loaded — confirm the values below');
    };
    reader.onerror = () => toast('Could not read that image.');
    reader.readAsDataURL(file);
    return;
  }

  if (target.id === 'import-file' && target.files?.[0]) {
    const file = target.files[0];
    const reader = new FileReader();
    reader.onload = () => {
      try {
        const imported = JSON.parse(String(reader.result));
        if (!imported || !imported.profile || !Array.isArray(imported.buildings)) {
          toast('That file is not a Doomsday Commander export.');
          return;
        }
        state = normalizeState(imported);
        compareIds = [];
        screenshotPreview = null;
        commit('Data imported');
      } catch (error) {
        toast('Could not read that file.');
      }
    };
    reader.readAsText(file);
    target.value = '';
  }
});

function completeStep(dataset) {
  const kind = dataset.kind;
  const name = dataset.name;
  const target = num(dataset.target);
  const subtype = dataset.subtype;
  const heroId = dataset.hero;

  if (kind === 'building') {
    const building = state.buildings.find((item) => item.name === name);
    if (building) building.level = Math.max(building.level, target);
  } else if (kind === 'research') {
    const research = state.research.find((item) => item.name === name);
    if (research) research.level = Math.max(research.level, target);
  } else if (kind === 'hero') {
    const hero = state.heroes.find((item) => item.id === heroId);
    if (hero) {
      if (subtype === 'skill') {
        const lowest = hero.skills.indexOf(Math.min(...hero.skills));
        hero.skills[lowest] = Math.max(hero.skills[lowest], target);
      } else {
        hero.level = Math.max(hero.level, target);
      }
    }
  }
  commit('Step marked complete');
}

/* ----------------------------------------------------------------------- boot */

save();
render();
setInterval(updateCountdowns, 1000);
