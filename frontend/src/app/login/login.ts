import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../services/auth';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './login.html',
  styleUrl: './login.css'
})
export class Login {
  private auth = inject(AuthService);
  private router = inject(Router);

  expired = this.auth.expired;
  username = '';
  password = '';
  error = signal('');

  login(): void {
    this.auth.login(this.username.trim(), this.password).subscribe({
      next: () => {
        const route = this.auth.homeRoute();
        this.router.navigate([route?.path ?? '/home'], { queryParams: route?.queryParams, replaceUrl: true });
      },
      error: err => this.error.set(err.status === 403
        ? err.error?.detail ?? err.error?.message ?? 'Access denied.'
        : 'Login failed. Check your credentials.')
    });
  }
}
