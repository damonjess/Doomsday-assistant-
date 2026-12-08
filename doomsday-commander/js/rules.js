// Editable recommendation, planner and hero rules.
// This module owns every opinion the app expresses. Change weights or assumptions here and the
// dashboard, recommendation list and planner update together.

import { emptyCost, costKey, estimateCost } from './data.js';

export const DEFAULT_WEIGHTS = {
  balanced: { goal: 1.0, efficiency: 1.0, benefit: 1.0, prereq: 1.0, event: 0.8, opportunity: 1.0, blocking: 0.8 },
  ftp: { goal: 1.1, efficiency: 1.4, benefit: 0.9, prereq: 1.0, event: 0.7, opportunity: 1.2, blocking: 0.8 },
  pve: { goal: 1.3, efficiency: 0.9, benefit: 1.2, prereq: 0.9, event: 0.9, opportunity: 0.9, blocking: 0.7 },
  pvp: { goal: 1.3, efficiency: 0.9, benefit: 1.2, prereq: 1.0, event: 1.0, opportunity: 0.9, blocking: 0.8 },
  power: { goal: 1.3, efficiency: 0.8, benefit: 1.3, prereq: 0.9, event: 0.9, opportunity: 0.8, blocking: 0.7 }
};

export const FACTOR_LABELS = {
  goal: 'Goal progress',
  efficiency: 'Resource efficiency',
  benefit: 'Game benefit',
  prereq: 'Prerequisite value',
  event: 'Event timing',
  opportunity: 'Opportunity cost',
  blocking: 'Unlocks / blocks'
};

export const PLANNER_ASSUMPTIONS = [
  'Buildings cannot exceed your Headquarters level; each Headquarters level expects Barracks, Garage, Range and Research Lab within one level.',
  'Research cannot exceed your Headquarters or Research Lab level.',
  'A troop tier needs the matching production building (Barracks, Garage or Range) at that level.',
  'These are planning assumptions, not confirmed game rules. Edit them in rules.js if your game differs.'
];

export const PINNED_GOALS = [
  { id: 'hq', label: 'Next Headquarters level', blurb: 'Clear the core-building prerequisites, then push Headquarters.' },
  { id: 'pve', label: 'PvE / zombie power', blurb: 'Hero damage, combat research and sustainable troops.' },
  { id: 'pvp', label: 'PvP defence', blurb: 'Wall, defence research, hospital and PvP heroes.' },
  { id: 'troop-infantry', label: 'Build an Infantry army', blurb: 'Barracks, training research and the next Infantry tier.' },
  { id: 'troop-rider', label: 'Build a Rider army', blurb: 'Garage, training research and the next Rider tier.' },
  { id: 'troop-hunter', label: 'Build a Hunter army', blurb: 'Range, training research and the next Hunter tier.' },
  { id: 'event', label: 'Prepare for the next event', blurb: 'Spend only what the event actually scores.' }
];

const CORE_BUILDINGS = ['Barracks', 'Garage', 'Range', 'Research Lab'];

export function levelOf(state, name) {
  return state.buildings.find((b) => b.name === name)?.level ?? 0;
}

export function researchLevel(state, name) {
  return state.research.find((r) => r.name === name)?.level ?? 0;
}

export function resolveCost(state, kind, name, targetLevel) {
  const key = costKey(kind, name, targetLevel);
  const override = state.costs?.[key];
  if (override) {
    if (override.known === false) {
      return { ...emptyCost(), fragments: 0, key, source: 'unknown', known: false };
    }
    return { ...emptyCost(), ...override, key, source: 'user', known: true };
  }
  return { ...estimateCost(kind, targetLevel), fragments: 0, key };
}

/** Applies a saved user cost to a candidate whose estimate is built by hand. */
function customCost(state, key, fallback) {
  const override = state.costs?.[key];
  if (!override) return { ...fallback, key };
  if (override.known === false) return { ...fallback, key, known: false, source: 'unknown' };
  return { ...fallback, ...override, key, known: true, source: 'user' };
}

function hqLevel(state) {
  return levelOf(state, 'Headquarters') || state.profile.hqLevel || 1;
}

function makeCandidate(state, data, hq) {
  const { kind, name, targetLevel, hero, subtype } = data;
  let cost = resolveCost(state, kind, name, targetLevel);
  const prerequisites = [];
  let benefit = '';
  let detail = '';

  if (kind === 'building') {
    if (name === 'Headquarters') {
      const low = CORE_BUILDINGS.filter((core) => levelOf(state, core) < hq - 1);
      low.forEach((core) => prerequisites.push(`${core} to at least ${hq - 1} (currently ${levelOf(state, core)})`));
      benefit = 'Unlocks the next tier of buildings, research and troops.';
      detail = `Headquarters ${hq} → ${targetLevel}`;
    } else {
      if (targetLevel > hq) prerequisites.push(`Headquarters to ${targetLevel} first`);
      benefit = 'Raises building power and supports higher-level queues.';
      detail = `${name} ${targetLevel - 1} → ${targetLevel}`;
    }
  } else if (kind === 'research') {
    const lab = levelOf(state, 'Research Lab');
    if (lab < targetLevel) prerequisites.push(`Research Lab to ${targetLevel} (currently ${lab})`);
    benefit = 'Permanent stat and economy bonuses that survive every march.';
    detail = `${name} research ${targetLevel - 1} → ${targetLevel}`;
  } else if (kind === 'hero') {
    if (subtype === 'skill') {
      const skill = Math.min(...(hero.skills?.length ? hero.skills : [0]));
      cost = customCost(state, `hero-skill:${hero.name}:${hero.level}`, {
        ...resolveCost(state, 'hero', hero.name, hero.level),
        xp: 0,
        medals: Math.round(20 + hero.level),
        fragments: 0,
        minutes: 0
      });
      if (hero.fragments < 20) prerequisites.push('20 skill medals or fragments (not tracked exactly)');
      benefit = `Improves ${hero.name}'s ${hero.role} performance.`;
      detail = `${hero.name} skill ${skill} → ${skill + 1}`;
    } else {
      if (hero.level >= 70) prerequisites.push('High-level XP curve — confirm the cost');
      benefit = `Raises ${hero.name}'s stats and skill scaling.`;
      detail = `${hero.name} Lv ${hero.level} → ${hero.level + 1}`;
    }
  } else if (kind === 'troop' && subtype === 'train') {
    const tier = targetLevel;
    const production = data.productionBuilding || 'Barracks';
    const productionLevel = levelOf(state, production);
    if (productionLevel < tier) prerequisites.push(`${production} to ${tier} (currently ${productionLevel})`);
    cost = customCost(state, costKey('troop', 'train', tier), {
      ...emptyCost(),
      food: 90000 * tier,
      wood: 70000 * tier,
      steel: 18000 * tier,
      gasoline: 4000 * tier,
      minutes: 45 * tier,
      source: 'demo',
      known: true,
      fragments: 0
    });
    benefit = `Adds Tier ${tier} power; strongest for troop-power and PvP goals.`;
    detail = `Train 5,000 Tier ${tier} troops`;
  } else if (kind === 'troop' && subtype === 'heal') {
    const hospital = levelOf(state, 'Hospital');
    if (hospital < 15) prerequisites.push(`Hospital to 15 (currently ${hospital})`);
    cost = customCost(state, costKey('troop', 'heal', 0), { ...emptyCost(), steel: 250000, minutes: 30, source: 'demo', known: true, fragments: 0 });
    benefit = 'Recovers power you already paid for — usually the cheapest power in the game.';
    detail = 'Heal wounded troops';
  } else if (kind === 'economy' && subtype === 'gather') {
    cost = customCost(state, costKey('economy', 'gather', 0), { ...emptyCost(), minutes: 60, source: 'demo', known: true, fragments: 0 });
    benefit = 'Steady food and wood income without spending speedups.';
    detail = 'Run a gathering march';
  } else if (kind === 'economy' && subtype === 'save-gems') {
    cost = customCost(state, costKey('economy', 'save-gems', 0), { ...emptyCost(), source: 'demo', known: true, fragments: 0 });
    benefit = 'Keeps a gem reserve for an event you actually care about.';
    detail = 'Save gems instead of spending them';
  } else if (kind === 'economy' && subtype === 'speedup') {
    cost = customCost(state, costKey('economy', 'speedup', 0), { ...emptyCost(), source: 'demo', known: true, fragments: 0 });
    benefit = 'Finishes the queue you already started instead of starting a new spend.';
    detail = 'Use construction speedups on the current queue';
  } else if (kind === 'economy' && subtype === 'daily') {
    cost = { ...emptyCost(), key: costKey('economy', 'daily', 0), source: 'user', known: true, fragments: 0 };
    benefit = 'Free actions you should not miss: spend stamina, refill queues, check the shield and collect idle production.';
    detail = 'Daily priorities';
  } else if (kind === 'economy' && subtype === 'weekly') {
    cost = { ...emptyCost(), key: costKey('economy', 'weekly', 0), source: 'user', known: true, fragments: 0 };
    benefit = 'Weekly planning: bank speedups and gems for the event you actually want to score in.';
    detail = 'Weekly priorities';
  }

  return {
    id: `${kind}:${name}:${targetLevel}:${subtype || ''}`,
    kind,
    name,
    targetLevel,
    category: data.category,
    tags: data.tags || [],
    subtype: subtype || '',
    heroId: hero?.id || '',
    hero,
    productionBuilding: data.productionBuilding,
    cost,
    prerequisites,
    timeMinutes: cost.minutes || 0,
    benefit,
    detail
  };
}

export function buildCandidates(state) {
  const hq = hqLevel(state);
  const list = [];
  const push = (data) => list.push(makeCandidate(state, data, hq));

  state.buildings.forEach((building) => {
    if (building.level >= 39) return;
    if (building.name !== 'Headquarters' && building.level + 1 > hq) return;
    push({ kind: 'building', name: building.name, targetLevel: building.level + 1, category: 'Buildings', tags: ['build'] });
  });

  state.research.forEach((research) => {
    if (research.level + 1 > hq) return;
    push({ kind: 'research', name: research.name, targetLevel: research.level + 1, category: 'Research', tags: ['research'] });
  });

  state.heroes.forEach((hero) => {
    if (hero.level < 80) {
      push({ kind: 'hero', name: hero.name, targetLevel: hero.level + 1, category: 'Heroes', tags: ['hero'], hero, subtype: 'level' });
    }
    const lowest = Math.min(...(hero.skills?.length ? hero.skills : [0]));
    if (lowest < 10) {
      push({ kind: 'hero', name: hero.name, targetLevel: lowest + 1, category: 'Heroes', tags: ['hero'], hero, subtype: 'skill' });
    }
  });

  const maxTier = Math.max(...state.troops.map((troop) => troop.tier), 0);
  if (maxTier < 10) {
    const productionByType = { Infantry: 'Barracks', Rider: 'Garage', Hunter: 'Range' };
    const type = TROOP_TYPE_FOR_TIER(state) || 'Infantry';
    push({
      kind: 'troop',
      name: `Tier ${maxTier + 1} ${type}`,
      targetLevel: maxTier + 1,
      category: 'Troops',
      tags: ['train'],
      subtype: 'train',
      productionBuilding: productionByType[type]
    });
  }
  push({ kind: 'troop', name: 'Heal wounded troops', targetLevel: 0, category: 'Troops', tags: ['heal'], subtype: 'heal' });
  push({ kind: 'economy', name: 'Run a gathering march', targetLevel: 0, category: 'Economy', tags: ['gather'], subtype: 'gather' });
  push({ kind: 'economy', name: 'Save gems for the next event', targetLevel: 0, category: 'Economy', tags: ['gems'], subtype: 'save-gems' });
  push({ kind: 'economy', name: 'Use construction speedups', targetLevel: 0, category: 'Economy', tags: ['speedups'], subtype: 'speedup' });
  push({ kind: 'economy', name: 'Daily priorities', targetLevel: 0, category: 'Routine', tags: ['stamina', 'gather'], subtype: 'daily' });
  push({ kind: 'economy', name: 'Weekly priorities', targetLevel: 0, category: 'Routine', tags: ['speedups', 'gems'], subtype: 'weekly' });

  return list;
}

function TROOP_TYPE_FOR_TIER(state) {
  const counts = { Infantry: 0, Rider: 0, Hunter: 0 };
  state.troops.forEach((troop) => {
    if (counts[troop.type] !== undefined) counts[troop.type] += troop.count;
  });
  return Object.entries(counts).sort((a, b) => b[1] - a[1])[0]?.[0];
}

function goalFactor(candidate, state) {
  const goal = state.profile.goal || 'balanced';
  if (candidate.kind === 'hero') {
    const hero = candidate.hero;
    if (!hero) return 0.3;
    if (goal === 'pve') return clamp((hero.pve ?? 5) / 10, 0.1, 1);
    if (goal === 'pvp') return clamp((hero.pvp ?? 5) / 10, 0.1, 1);
    if (goal === 'power') return clamp(0.5 + (hero.utility ?? 5) / 20, 0.1, 1);
    return clamp(0.45 + ((hero.pve ?? 5) + (hero.pvp ?? 5)) / 40, 0.1, 1);
  }
  const byGoal = {
    balanced: { building: 0.9, research: 0.9, troop: 0.7, economy: 0.6 },
    ftp: { building: 0.7, research: 0.95, troop: 0.55, economy: 1 },
    pve: { building: 0.4, research: 0.85, troop: 0.85, economy: 0.5 },
    pvp: { building: 0.7, research: 0.95, troop: 0.95, economy: 0.4 },
    power: { building: 0.45, research: 0.7, troop: 1, economy: 0.4 }
  };
  const table = byGoal[goal] || byGoal.balanced;
  let base = table[candidate.kind] ?? 0.5;
  if (candidate.name === 'Headquarters') base = Math.max(base, 0.95);
  if (candidate.kind === 'building' && CORE_BUILDINGS.includes(candidate.name)) base += 0.05;
  return clamp(base, 0.1, 1);
}

function efficiencyFactor(state, candidate) {
  if (!candidate.cost.known) return 0.2;
  const cost = candidate.cost;
  const spend = cost.food + cost.wood + cost.steel + cost.gasoline + cost.gems * 50;
  if (spend === 0) return 0.85;
  const stock = state.resources.food + state.resources.wood + state.resources.steel
    + state.resources.gasoline + state.resources.gems * 50;
  const ratio = spend / Math.max(stock, 1);
  return clamp(1 - ratio / 1.6, 0.15, 1);
}

function benefitFactor(candidate) {
  const base = {
    building: candidate.name === 'Headquarters' ? 1 : 0.65,
    research: 0.78,
    hero: 0.72,
    troop: 0.82,
    economy: 0.45
  }[candidate.kind] ?? 0.5;
  return base;
}

function eventFactor(state, candidate) {
  const now = Date.now();
  const tags = candidate.tags || [];
  const relevant = state.events.filter((event) => {
    const end = Date.parse(event.end);
    const start = Date.parse(event.start);
    if (Number.isNaN(end) || Number.isNaN(start)) return false;
    return end >= now && start <= now + 48 * 3600 * 1000;
  });
  if (relevant.some((event) => event.tags?.some((tag) => tags.includes(tag)))) return 1;
  if (relevant.some((event) => Date.parse(event.start) <= now + 48 * 3600 * 1000)) return 0.7;
  return 0.3;
}

function opportunityFactor(state, candidate) {
  let score = 1;
  if (candidate.cost.gems > 0) score -= 0.35;
  if (candidate.cost.food > state.resources.food * 0.7) score -= 0.25;
  const now = Date.now();
  const speedEvent = state.events.some((event) => {
    const start = Date.parse(event.start);
    return !Number.isNaN(start) && start >= now && start <= now + 72 * 3600 * 1000 && event.tags?.includes('speedups');
  });
  if (speedEvent && (candidate.tags.includes('speedups') || candidate.kind === 'building')) score -= 0.2;
  return clamp(score, 0.1, 1);
}

function blockingFactor(state, candidate) {
  const pinned = state.profile.pinnedGoal || 'hq';
  if (pinned === 'hq') {
    if (candidate.name === 'Headquarters') return 1;
    if (CORE_BUILDINGS.includes(candidate.name)) return 0.9;
  }
  if (pinned === 'event') {
    const next = nextEvent(state);
    if (next && candidate.tags?.some((tag) => next.tags?.includes(tag))) return 0.9;
  }
  if (pinned.startsWith('troop-') && ['Barracks', 'Garage', 'Range', 'Training'].includes(candidate.name)) return 0.9;
  if (pinned === 'pvp' && (candidate.name === 'Wall' || candidate.name === 'Defense' || candidate.name === 'Hospital')) return 0.9;
  if (pinned === 'pve' && candidate.kind === 'hero') return 0.85;
  return 0.5;
}

export function scoreCandidates(state, overrideWeights) {
  const goal = state.profile.goal || 'balanced';
  const weights = overrideWeights || state.weights || DEFAULT_WEIGHTS[goal] || DEFAULT_WEIGHTS.balanced;
  const weightSum = Object.values(weights).reduce((sum, value) => sum + (Number(value) || 0), 0) || 1;

  return buildCandidates(state).map((candidate) => {
    const factors = {
      goal: goalFactor(candidate, state),
      efficiency: efficiencyFactor(state, candidate),
      benefit: benefitFactor(candidate),
      prereq: candidate.prerequisites.length ? 0.15 : 0.9,
      event: eventFactor(state, candidate),
      opportunity: opportunityFactor(state, candidate),
      blocking: blockingFactor(state, candidate)
    };
    const total = Object.entries(factors).reduce((sum, [key, value]) => sum + value * (Number(weights[key]) || 0), 0) / weightSum;
    const confidence = !candidate.cost.known
      ? 'low'
      : candidate.prerequisites.length
        ? 'medium'
        : candidate.cost.source === 'demo' ? 'medium' : 'high';
    return {
      ...candidate,
      title: candidate.detail,
      factors,
      score: Math.round(total * 1000) / 10,
      confidence,
      why: whyText(candidate, factors),
      saveInstead: saveText(state, candidate)
    };
  }).sort((a, b) => b.score - a.score);
}

function whyText(candidate, factors) {
  const top = Object.entries(factors)
    .sort((a, b) => b[1] - a[1])
    .slice(0, 2)
    .map(([key]) => FACTOR_LABELS[key].toLowerCase());
  return `${candidate.benefit} Strongest on ${top.join(' and ')}.`;
}

function saveText(state, candidate) {
  const event = nextEvent(state);
  if (event && event.tags?.includes('speedups') && (candidate.kind === 'building' || candidate.tags.includes('speedups'))) {
    return `Hold speedups for ${event.name} instead of finishing this early.`;
  }
  if (candidate.kind === 'building') {
    return `Keep about ${shortNumber(candidate.cost.food + candidate.cost.wood)} food and wood banked so the pinned plan does not stall.`;
  }
  if (candidate.kind === 'hero') {
    return 'Bank the medals until you have enough for a full skill level instead of partial spending.';
  }
  return 'Save the unspent resources for the next step in the planner.';
}

function nextEvent(state) {
  const now = Date.now();
  return state.events
    .filter((event) => Date.parse(event.end) >= now)
    .sort((a, b) => Date.parse(a.start) - Date.parse(b.start))[0] || null;
}

function shortNumber(value) {
  const number = Number(value) || 0;
  if (number >= 1e9) return `${(number / 1e9).toFixed(1)}B`;
  if (number >= 1e6) return `${(number / 1e6).toFixed(1)}M`;
  if (number >= 1e3) return `${(number / 1e3).toFixed(0)}K`;
  return String(Math.round(number));
}

/* ---------------------------------------------------------------- planner */

export function buildPlan(state) {
  const pin = state.profile.pinnedGoal || 'hq';
  const hq = hqLevel(state);
  const steps = [];
  const add = (candidate, note) => steps.push(stepFromCandidate(candidate, note));
  const candidate = (kind, name, target, extra = {}) => makeCandidate(state, {
    kind, name, targetLevel: target, category: 'Plan', tags: extra.tags || [], ...extra
  }, hq);

  if (pin === 'hq') {
    CORE_BUILDINGS.forEach((name) => {
      const current = levelOf(state, name);
      for (let target = current + 1; target <= hq; target++) {
        add(candidate('building', name, target, { category: 'Buildings', tags: ['build'] }), 'Core prerequisite for the Headquarters push.');
      }
    });
    add(candidate('building', 'Headquarters', hq + 1, { category: 'Buildings', tags: ['build'] }), 'The pinned long-term goal.');
    add(candidate('research', 'Economy', Math.min(hq, researchLevel(state, 'Economy') + 1), { category: 'Research', tags: ['research'] }), 'Keeps the economy moving while the Headquarters queue runs.');
  } else if (pin === 'pve') {
    const hero = [...state.heroes].sort((a, b) => (b.pve || 0) - (a.pve || 0))[0];
    if (hero) {
      add(candidate('hero', hero.name, hero.level + 1, { category: 'Heroes', tags: ['hero'], hero, subtype: 'level' }), `Top PvE hero (${hero.pve}/10).`);
      if (Math.min(...hero.skills) < 10) {
        add(candidate('hero', hero.name, Math.min(...hero.skills) + 1, { category: 'Heroes', tags: ['hero'], hero, subtype: 'skill' }), 'Raise the lowest skill first for the cheapest damage gain.');
      }
    }
    add(candidate('research', 'Combat', Math.min(hq, researchLevel(state, 'Combat') + 1), { category: 'Research', tags: ['research'] }), 'Permanent damage for every march.');
    add(candidate('research', 'Gathering', Math.min(hq, researchLevel(state, 'Gathering') + 1), { category: 'Research', tags: ['research'] }), 'Feeds stamina-hungry PvE sessions.');
  } else if (pin === 'pvp') {
    add(candidate('building', 'Wall', Math.min(hq, levelOf(state, 'Wall') + 1), { category: 'Buildings', tags: ['build'] }), 'Wall is the cheapest visible defence gain.');
    add(candidate('research', 'Defense', Math.min(hq, researchLevel(state, 'Defense') + 1), { category: 'Research', tags: ['research'] }), 'Reduces losses when you are attacked.');
    add(candidate('building', 'Hospital', Math.min(hq, levelOf(state, 'Hospital') + 1), { category: 'Buildings', tags: ['build'] }), 'More beds means more power recovered after a hit.');
    const hero = [...state.heroes].sort((a, b) => (b.pvp || 0) - (a.pvp || 0))[0];
    if (hero) add(candidate('hero', hero.name, hero.level + 1, { category: 'Heroes', tags: ['hero'], hero, subtype: 'level' }), `Top PvP hero (${hero.pvp}/10).`);
  } else if (pin.startsWith('troop-')) {
    const type = pin.replace('troop-', '');
    const building = { infantry: 'Barracks', rider: 'Garage', hunter: 'Range' }[type.toLowerCase()] || 'Barracks';
    add(candidate('building', building, Math.min(hq, levelOf(state, building) + 1), { category: 'Buildings', tags: ['build'] }), `Production building for ${type} troops.`);
    add(candidate('research', 'Training', Math.min(hq, researchLevel(state, 'Training') + 1), { category: 'Research', tags: ['research'] }), 'Training speed and capacity.');
    const maxTier = Math.max(...state.troops.filter((t) => t.type.toLowerCase() === type.toLowerCase()).map((t) => t.tier), 1);
    add(candidate('troop', `Tier ${maxTier + 1} ${type}`, maxTier + 1, {
      category: 'Troops', tags: ['train'], subtype: 'train', productionBuilding: building
    }), 'The payoff step for this goal.');
  } else if (pin === 'event') {
    const event = nextEvent(state);
    const tags = event?.tags || [];
    if (tags.includes('build')) add(candidate('building', 'Barracks', Math.min(hq, levelOf(state, 'Barracks') + 1), { category: 'Buildings', tags: ['build'] }), `Scores building power during ${event?.name || 'the event'}.`);
    if (tags.includes('research')) add(candidate('research', 'Combat', Math.min(hq, researchLevel(state, 'Combat') + 1), { category: 'Research', tags: ['research'] }), 'Scores research power.');
    if (tags.includes('train')) {
      const maxTier = Math.max(...state.troops.map((t) => t.tier), 1);
      add(candidate('troop', `Tier ${maxTier} troops`, maxTier, { category: 'Troops', tags: ['train'], subtype: 'train', productionBuilding: 'Barracks' }), 'Train during the scoring window, not before it.');
    }
    add({
      id: 'event:speedups:0:', kind: 'event', name: 'Save speedups', targetLevel: 0, category: 'Event',
      tags: ['speedups'], subtype: 'save', cost: { ...emptyCost(), fragments: 0, known: true }, prerequisites: [],
      timeMinutes: 0, benefit: 'Speedups spent before the event cannot score during it.', detail: 'Bank speedups until the event starts'
    }, 'No cost — this is a hold recommendation.');
  }

  return finalizeSteps(state, steps);
}

function stepFromCandidate(candidate, note) {
  return {
    id: candidate.id,
    title: candidate.detail,
    category: candidate.category,
    cost: candidate.cost,
    minutes: candidate.cost.minutes || 0,
    prerequisites: candidate.prerequisites,
    note,
    payload: {
      kind: candidate.kind,
      name: candidate.name,
      targetLevel: candidate.targetLevel,
      subtype: candidate.subtype,
      heroId: candidate.heroId,
      productionBuilding: candidate.productionBuilding
    },
    informational: candidate.kind === 'event' || candidate.kind === 'economy',
    status: 'locked'
  };
}

function isStepComplete(state, step) {
  const payload = step.payload;
  if (step.informational) return false;
  if (payload.kind === 'building') return levelOf(state, payload.name) >= payload.targetLevel;
  if (payload.kind === 'research') return researchLevel(state, payload.name) >= payload.targetLevel;
  if (payload.kind === 'hero') {
    const hero = state.heroes.find((item) => item.id === payload.heroId);
    if (!hero) return true;
    if (payload.subtype === 'skill') return Math.min(...hero.skills) >= payload.targetLevel;
    return hero.level >= payload.targetLevel;
  }
  return false;
}

function finalizeSteps(state, steps) {
  let seenPending = false;
  return steps.map((step) => {
    if (step.informational) return { ...step, status: 'info' };
    if (isStepComplete(state, step)) return { ...step, status: 'done' };
    if (!seenPending) {
      seenPending = true;
      return { ...step, status: 'next' };
    }
    return { ...step, status: 'locked' };
  });
}

/* ------------------------------------------------------------------ heroes */

export function heroAdvice(state) {
  const goal = state.profile.goal || 'balanced';
  const ranked = [...state.heroes]
    .map((hero) => ({ hero, score: Math.round(heroScore(hero, goal) * 100) }))
    .sort((a, b) => b.score - a.score);
  const top = ranked[0];
  const alternative = ranked[1];
  const warning = top && alternative
    ? `Investing in ${top.hero.name} means ${alternative.hero.name} (Lv ${alternative.hero.level}, skills ${alternative.hero.skills.join('/')}) receives the next fragments and medals instead. Confirm that matches your goal before spending.`
    : 'Add at least two heroes to see the trade-off between investment targets.';
  const materialPlan = top ? {
    hero: top.hero,
    fragments: `Save fragments for ${top.hero.name}'s next star (${top.hero.fragments} saved).`,
    experience: `Level ${top.hero.name} toward 60+ before spreading XP across the roster.`,
    medals: `Raise ${top.hero.name}'s lowest skill (${Math.min(...top.hero.skills)}/10) first.`
  } : null;
  return { ranked, top, alternative, warning, materialPlan };
}

function heroScore(hero, goal) {
  const rating = goal === 'pve' ? hero.pve : goal === 'pvp' ? hero.pvp : ((hero.pve + hero.pvp) / 2);
  const skills = hero.skills?.length ? hero.skills.reduce((sum, value) => sum + value, 0) / hero.skills.length : 0;
  return clamp((rating || 0) / 10, 0, 1) * 0.5
    + clamp(hero.level / 80, 0, 1) * 0.3
    + clamp(skills / 10, 0, 1) * 0.2
    + (hero.fragments >= 20 ? 0.05 : 0);
}

/* ------------------------------------------------------------------ events */

export function eventAdvice(state, event) {
  const tags = event.tags || [];
  const now = Date.now();
  const start = Date.parse(event.start);
  const end = Date.parse(event.end);
  const active = !Number.isNaN(start) && !Number.isNaN(end) && now >= start && now <= end;
  const upcoming = !Number.isNaN(start) && start > now;
  const spend = [];
  const save = [];

  if (tags.includes('build')) spend.push('Queue a building upgrade that finishes inside the event window.');
  if (tags.includes('research')) spend.push('Start a research upgrade if the queue is free.');
  if (tags.includes('train')) spend.push('Train troops during the window, not the night before.');
  if (tags.includes('stamina')) spend.push('Use stamina while the event is scoring.');
  if (tags.includes('heal')) spend.push('Heal wounded troops before the event ends.');
  if (tags.includes('gather')) spend.push('Send gathering marches so they return inside the window.');
  if (tags.includes('gems')) save.push('Do not spend gems before you know the event rewards.');
  if (tags.includes('speedups')) save.push('Bank speedups until the event starts.');
  if (upcoming) save.push('Wait for the event to begin before spending resources or speedups.');
  if (!active && !upcoming) save.push('This event has ended — keep the resources for the next one.');
  if (!spend.length) spend.push('No scoring actions selected yet — edit the event and tick what it scores.');

  return { active, upcoming, spend, save };
}

/* ----------------------------------------------------------------- helpers */

export function clamp(value, min, max) {
  return Math.max(min, Math.min(max, Number(value) || 0));
}

export function nextEventFor(state) {
  return nextEvent(state);
}
