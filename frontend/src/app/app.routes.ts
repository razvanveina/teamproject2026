import { Routes } from '@angular/router';
import { Home } from './home/home';
import { UserTable } from './user-table/user-table';
import { UserDialog } from './user-dialog/user-dialog';
import { Login } from './login/login';
import { Accounts } from './accounts/accounts';
import { AccountForm } from './account-form/account-form';
import { authGuard } from './guards/auth-guard';
import { loginGuard, workplaceGuard } from './guards/workplace-guard';
import { DialogPage } from './dialog-page/dialog-page';
import { ReceivingApp } from './receiving-app/receiving-app';
import { ReceivingOrders } from './receiving-orders/receiving-orders';
import { DialogForm } from './dialog-form/dialog-form';
import { TransportApp } from './transport-app/transport-app';
import { Processes } from './processes/processes';
import { Stock } from './stock/stock';
import { Shipping } from './shipping/shipping';
import { PickingApp } from './picking-app/picking-app';
import { DecantingApp } from './decanting-app/decanting-app';
import { InventoryApp } from './inventory-app/inventory-app';
import { RetrievalOrders } from './retrieval-orders/retrieval-orders';
import { ToteTransport } from './tote-transport/tote-transport';
import { SimManagement } from './simulator/sim-management/sim-management';
import { SimPicking } from './simulator/sim-picking/sim-picking';
import { SimVisualization } from './simulator/sim-visualization/sim-visualization';
import { SimTesting } from './simulator/sim-testing/sim-testing';
import { QualityCheck } from './quality-check/quality-check';

export const routes: Routes = [
    { path: 'login', component: Login, title: 'Login', canActivate: [loginGuard] },
    {
        path: '',
        canActivate: [authGuard],
        canActivateChild: [workplaceGuard],
        children: [
            { path: 'home', component: Home, title: 'Home' },
            { path: 'users', component: UserTable, title: 'Users' },
            { path: 'users/add', component: UserDialog, title: 'Users - Add' },
            { path: 'users/edit/:id', component: UserDialog, title: 'Users - Edit' },
            { path: 'dialogs/:entity', component: DialogPage },
            { path: 'dialogs/:entity/add', component: DialogForm },
            { path: 'dialogs/:entity/edit/:id', component: DialogForm },
            { path: '', redirectTo: 'home', pathMatch: 'full' },
            { path: 'receiving', component: ReceivingApp, title: 'Receiving' },
			{ path: 'receiving/orders', component: ReceivingOrders },
            { path: 'shipping', component: Shipping, title: 'Shipping' },
            { path: 'transport', component: TransportApp, title: 'Transport' },
            { path: 'decanting', component: DecantingApp, title: 'Decanting' },
            { path: 'processes', component: Processes, title: 'Processes' },
            { path: 'stock', component: Stock, title: 'Stock' },
            { path: 'picking', component: PickingApp, title: 'Picking' },
			{ path: 'picking/orders', component: RetrievalOrders },
            { path: 'inventory', component: InventoryApp, title: 'Inventory' },
            { path: 'toteTransport', component: ToteTransport, title: 'Tote Transport' },
            { path: 'qualityCheck', component: QualityCheck, title: 'Quality Check' },
            { path: 'sim/management', component: SimManagement, title: 'SIM-Management'},
            { path: 'sim/picking', component: SimPicking, title: 'Automatic Picking'},
            { path: 'sim/visualization', component: SimVisualization, title: 'SIM-Visualization'},
            { path: 'sim/testing', component: SimTesting, title: 'SIM-Testing'},
            { path: 'accounts', component: Accounts, title: 'Accounts' },
            { path: 'accounts/add', component: AccountForm, title: 'Accounts - Add' }
        ]
    },
    { path: '**', redirectTo: 'home' }
];