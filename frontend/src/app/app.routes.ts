import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'sale' },
  { path: 'sale', loadComponent: () => import('./pages/sale/sale').then(m => m.Sale) },
  { path: 'dashboard', loadComponent: () => import('./pages/dashboard/dashboard').then(m => m.Dashboard) },
  { path: 'simulator', loadComponent: () => import('./pages/simulator/simulator').then(m => m.Simulator) },
  { path: '**', redirectTo: 'sale' },
];
