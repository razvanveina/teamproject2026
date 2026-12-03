export interface WorkplaceRoute {
  path: string;
  title: string;
  queryParams?: Record<string, string>;
  extraPaths?: string[];
}

export const WORKPLACE_ROUTES: Record<string, WorkplaceRoute> = {
  transport: { path: '/transport', title: 'Transport' },
  receiving: { path: '/receiving', title: 'Receiving', extraPaths: ['/receiving/orders'] },
  decanting: { path: '/decanting', title: 'Decanting' },
  shipping: { path: '/shipping', title: 'Shipping' },
  toteTransport: { path: '/toteTransport', title: 'Tote Transport' },
  inventory: { path: '/inventory', title: 'Inventory' },
  picking_1: { path: '/sim/picking', title: 'Automatic Picking 1', queryParams: { station: '1' } },
  picking_2: { path: '/sim/picking', title: 'Automatic Picking 2', queryParams: { station: '2' } },
  picking_3: { path: '/sim/picking', title: 'Automatic Picking 3', queryParams: { station: '3' } },
};
