export interface WorkplaceRoute {
  path: string;
  title: string;
  window: string;
  queryParams?: Record<string, string>;
  extraPaths?: string[];
}

export const WORKPLACE_ROUTES: Record<string, WorkplaceRoute> = {
  transport: { path: '/transport', title: 'Transport', window: 'transport' },
  receiving: { path: '/receiving', title: 'Receiving', window: 'receiving', extraPaths: ['/receiving/orders'] },
  decanting: { path: '/decanting', title: 'Decanting', window: 'decanting' },
  shipping: { path: '/shipping', title: 'Shipping', window: 'shipping' },
  toteTransport: { path: '/toteTransport', title: 'Tote Transport', window: 'toteTransport' },
  inventory: { path: '/inventory', title: 'Inventory', window: 'inventory' },
  picking_1: { path: '/sim/picking', title: 'Automatic Picking', window: 'picking', queryParams: { station: '1' } },
  picking_2: { path: '/sim/picking', title: 'Automatic Picking', window: 'picking', queryParams: { station: '2' } },
  picking_3: { path: '/sim/picking', title: 'Automatic Picking', window: 'picking', queryParams: { station: '3' } },
  picking_4: { path: '/sim/picking', title: 'Automatic Picking', window: 'picking', queryParams: { station: '4' } },
  picking_5: { path: '/sim/picking', title: 'Automatic Picking', window: 'picking', queryParams: { station: '5' } },
};

export const WINDOW_ROUTES: WorkplaceRoute[] = [
  WORKPLACE_ROUTES['transport'],
  WORKPLACE_ROUTES['receiving'],
  WORKPLACE_ROUTES['decanting'],
  WORKPLACE_ROUTES['shipping'],
  WORKPLACE_ROUTES['toteTransport'],
  WORKPLACE_ROUTES['inventory'],
  { path: '/sim/picking', title: 'Automatic Picking', window: 'picking' },
  { path: '/qualityCheck', title: 'Quality Check', window: 'qualityCheck' },
];
