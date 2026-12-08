import { inject } from '@angular/core';
import { CanActivateChildFn, CanActivateFn, Params, Router } from '@angular/router';
import { AuthService } from '../services/auth';
import { WorkplaceRoute } from '../workplaces';

export const workplaceGuard: CanActivateChildFn = (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!auth.workplace() && auth.administration()) {
    return true;
  }

  const url = router.parseUrl(state.url);
  const segments = url.root.children['primary']?.segments ?? [];
  const path = '/' + segments.map(s => s.path).join('/');
  if (auth.allowedRoutes().some(route => isOnRoute(route, path, url.queryParams))) {
    return true;
  }

  const home = auth.homeRoute();
  if (!home) {
    auth.logout();
    return router.createUrlTree(['/login']);
  }
  return router.createUrlTree([home.path], { queryParams: home.queryParams });
};

function isOnRoute(route: WorkplaceRoute, path: string, queryParams: Params): boolean {
  const sameQuery = Object.entries(route.queryParams ?? {}).every(([key, value]) => queryParams[key] === value);
  const onMainPage = path === route.path && sameQuery;
  const onExtraPage = route.extraPaths?.includes(path) ?? false;
  return onMainPage || onExtraPage;
}

export const loginGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  if (!auth.token) {
    return true;
  }
  if (!auth.administration() && !auth.homeRoute()) {
    auth.logout();
    return true;
  }
  const home = auth.homeRoute();
  return inject(Router).createUrlTree([home?.path ?? '/home'], { queryParams: home?.queryParams });
};
