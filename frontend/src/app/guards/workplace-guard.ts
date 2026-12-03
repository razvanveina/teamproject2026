import { inject } from '@angular/core';
import { CanActivateChildFn, CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../services/auth';

export const workplaceGuard: CanActivateChildFn = (_route, state) => {
  const workplace = inject(AuthService).workplace();
  const router = inject(Router);
  if (!workplace) {
    return true;
  }

  const url = router.parseUrl(state.url);
  const segments = url.root.children['primary']?.segments ?? [];
  const path = '/' + segments.map(s => s.path).join('/');
  const sameQuery = Object.entries(workplace.queryParams ?? {}).every(([key, value]) => url.queryParams[key] === value);
  const onMainPage = path === workplace.path && sameQuery;
  const onExtraPage = workplace.extraPaths?.includes(path) ?? false;

  return onMainPage || onExtraPage
    ? true
    : router.createUrlTree([workplace.path], { queryParams: workplace.queryParams });
};

export const loginGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  if (!auth.token) {
    return true;
  }
  const workplace = auth.workplace();
  return inject(Router).createUrlTree([workplace?.path ?? '/home'], { queryParams: workplace?.queryParams });
};
