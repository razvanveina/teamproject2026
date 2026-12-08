import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from '../services/auth';
import { API_BASE_URL } from '../api.config';

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const token = auth.token;

  if (token && req.url.startsWith(API_BASE_URL + '/')) {
    req = req.clone({ setHeaders: { Authorization: `Bearer ${token}` } });
  }

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      const workplace = auth.workplace();
      if (error.status === 403 && workplace) {
        alert(`This action is not allowed for the ${workplace.title} workplace.`);
      } else if (error.status === 403 && auth.isLoggedIn() && !auth.administration()) {
        alert('This action is not allowed for your roles.');
      }
      return throwError(() => error);
    })
  );
};
