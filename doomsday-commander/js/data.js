// Data model, reference lists and demo data for Doomsday Commander.
// All game values in this file are SAMPLE data for the MVP. They are labelled in the UI and
// every one of them can be edited. Nothing here claims to be the game's authoritative curve.

export const STORAGE_KEY = 'doomsdayCommander.v1';

export const GOALS = [
  { id: 'balanced', label: 'Balanced development', blurb: 'Spread upgrades, avoid long bottlenecks.' },
  { id: 'ftp', label: 'Free-to-play growth', blurb: 'Protect resources, favour economy and research.' },
  { id: 'pve', label: 'PvE / zombie hunting', blurb: 'Hero damage, stamina efficiency, troop sustain.' },
  { id: 'pvp', label: 'PvP', blurb: 'Defence research, wall, troop power and PvP heroes.' },
  { id: 'power', label: 'Troop power', blurb: 'Highest total power per resource spent.' }
];

export const BUILDING_NAMES = [
  'Headquarters', 'Barracks', 'Garage', 'Range', 'Research Lab',
  'Hospital', 'Warehouse', 'Wall', 'Infirmary', 'Radar'
];

export const RESEARCH_NAMES = [
  'Economy', 'Food Production', 'Wood Production', 'Steel Production',
  'Gasoline Production', 'Combat', 'Defense', 'Training', 'Gathering', 'Logistics'
];

export const HERO_RARITIES = ['Common', 'Uncommon', 'Rare', 'Epic', 'Legendary', 'Mythic'];
export const HERO_ROLES = ['Tank', 'Damage', 'Support', 'Control', 'Assassin'];
export const TROOP_TYPES = ['Infantry', 'Rider', 'Hunter'];

export const EVENT_TAGS = [
  { id: 'build', label: 'Building power' },
  { id: 'research', label: 'Research power' },
  { id: 'train', label: 'Training troops' },
  { id: 'stamina', label: 'Stamina use' },
  { id: 'gems', label: 'Gem spending' },
  { id: 'speedups', label: 'Speedup use' },
  { id: 'heal', label: 'Healing' },
  { id: 'gather', label: 'Gathering' }
];

// Demo estimates only. The UI badges every value from here as "Demo estimate" and the user can
// replace it with a known number, or mark it unknown.
export const DEMO_COST_CURVE = {
  building: { food: 60000, wood: 55000, steel: 12000, gasoline: 0, gems: 0, minutes: 30, growth: 1.17, timeGrowth: 1.14 },
  research: { food: 45000, wood: 42000, steel: 9000, gasoline: 0, gems: 0, minutes: 40, growth: 1.18, timeGrowth: 1.15 },
  hero: { food: 0, wood: 0, steel: 0, gasoline: 0, gems: 0, minutes: 0, growth: 1.06, timeGrowth: 1 }
};

export function uid(prefix = 'id') {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) return `${prefix}-${crypto.randomUUID().slice(0, 8)}`;
  return `${prefix}-${Math.random().toString(36).slice(2, 10)}`;
}

export function costKey(kind, name, level) {
  return `${kind}:${name}:${level}`;
}

export function emptyCost() {
  return { food: 0, wood: 0, steel: 0, gasoline: 0, gems: 0, xp: 0, medals: 0, minutes: 0 };
}

export function estimateCost(kind, level) {
  const safeLevel = Math.max(1, Number(level) || 1);
  if (kind === 'hero') {
    return {
      ...emptyCost(),
      xp: Math.round(2500 * Math.pow(1.06, safeLevel)),
      medals: Math.round(15 + safeLevel * 1.5),
      source: 'demo',
      known: true
    };
  }
  const curve = DEMO_COST_CURVE[kind] || DEMO_COST_CURVE.building;
  const growth = Math.pow(curve.growth, safeLevel - 1);
  const timeGrowth = Math.pow(curve.timeGrowth, safeLevel - 1);
  return {
    food: Math.round(curve.food * growth),
    wood: Math.round(curve.wood * growth),
    steel: Math.round(curve.steel * growth),
    gasoline: Math.round(curve.gasoline * growth),
    gems: Math.round(curve.gems * growth),
    xp: 0,
    medals: 0,
    minutes: Math.round(curve.minutes * timeGrowth),
    source: 'demo',
    known: true
  };
}

function localInput(date) {
  const pad = (part) => String(part).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function createDemoState() {
  const now = Date.now();
  const hour = 3600 * 1000;
  const day = 24 * hour;
  return {
    version: 1,
    profile: {
      commander: 'Sample Commander',
      hqLevel: 24,
      goal: 'balanced',
      pinnedGoal: 'hq',
      shieldUntil: now + 18 * hour,
      dailyResetUtcHour: 0,
      notes: 'Demo profile. Replace every value with your own.'
    },
    buildings: [
      { id: 'b-hq', name: 'Headquarters', level: 24 },
      { id: 'b-barracks', name: 'Barracks', level: 22 },
      { id: 'b-garage', name: 'Garage', level: 22 },
      { id: 'b-range', name: 'Range', level: 21 },
      { id: 'b-lab', name: 'Research Lab', level: 23 },
      { id: 'b-hospital', name: 'Hospital', level: 20 },
      { id: 'b-warehouse', name: 'Warehouse', level: 21 },
      { id: 'b-wall', name: 'Wall', level: 18 }
    ],
    research: [
      { id: 'r-economy', name: 'Economy', level: 18 },
      { id: 'r-combat', name: 'Combat', level: 17 },
      { id: 'r-defense', name: 'Defense', level: 16 },
      { id: 'r-training', name: 'Training', level: 15 },
      { id: 'r-gathering', name: 'Gathering', level: 14 }
    ],
    heroes: [
      { id: 'h-miyamoto', name: 'Miyamoto Doichi', level: 60, rarity: 'Legendary', troopType: 'Infantry', role: 'Tank', skills: [5, 5, 5, 5, 5], fragments: 120, stars: 5, pve: 8, pvp: 9, utility: 6 },
      { id: 'h-norah', name: 'Norah', level: 58, rarity: 'Legendary', troopType: 'Rider', role: 'Damage', skills: [4, 4, 5, 4, 3], fragments: 64, stars: 4, pve: 9, pvp: 6, utility: 5 },
      { id: 'h-ammara', name: 'Ammara', level: 55, rarity: 'Epic', troopType: 'Hunter', role: 'Support', skills: [4, 3, 4, 3, 4], fragments: 38, stars: 4, pve: 7, pvp: 5, utility: 8 },
      { id: 'h-lynn', name: 'Lynne', level: 52, rarity: 'Epic', troopType: 'Infantry', role: 'Control', skills: [3, 3, 3, 4, 3], fragments: 22, stars: 3, pve: 5, pvp: 7, utility: 6 },
      { id: 'h-park', name: 'Park Dong-wook', level: 49, rarity: 'Epic', troopType: 'Rider', role: 'Damage', skills: [3, 2, 3, 2, 3], fragments: 12, stars: 3, pve: 6, pvp: 4, utility: 4 }
    ],
    troops: [
      { id: 't-10-inf', tier: 10, type: 'Infantry', count: 180000 },
      { id: 't-10-rid', tier: 10, type: 'Rider', count: 120000 },
      { id: 't-9-hun', tier: 9, type: 'Hunter', count: 95000 }
    ],
    resources: {
      food: 1800000,
      wood: 1500000,
      steel: 420000,
      gasoline: 180000,
      gems: 5200,
      stamina: 140,
      speedups: { construction: 1440, research: 720, training: 480, healing: 240 }
    },
    queues: [
      { id: 'q-construction', type: 'Construction', used: 1, capacity: 2, busyUntil: now + 2 * hour, note: 'Barracks upgrade' },
      { id: 'q-research', type: 'Research', used: 0, capacity: 1, busyUntil: 0, note: '' },
      { id: 'q-training', type: 'Training', used: 1, capacity: 2, busyUntil: now + 45 * 60 * 1000, note: 'Tier 10 Infantry' },
      { id: 'q-healing', type: 'Healing', used: 0, capacity: 1, busyUntil: 0, note: '' }
    ],
    events: [
      {
        id: 'e-zombie',
        name: 'Zombie Siege',
        start: localInput(new Date(now - 6 * hour)),
        end: localInput(new Date(now + 42 * hour)),
        rules: 'Sample event. Kill zombies for points; stamina spent during the window counts.',
        tags: ['stamina', 'train']
      },
      {
        id: 'e-duel',
        name: 'Alliance Duel',
        start: localInput(new Date(now + 2 * day)),
        end: localInput(new Date(now + 4 * day)),
        rules: 'Sample event. Upgrade power and train troops during the preparation day.',
        tags: ['build', 'research', 'train', 'speedups']
      }
    ],
    costs: {},
    weights: null,
    screenshotDraft: null,
    lastSaved: now
  };
}
