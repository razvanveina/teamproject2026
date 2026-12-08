import { Component, OnInit, OnDestroy, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Account, AccountApi, Role } from '../services/account';

@Component({
  selector: 'app-accounts',
  imports: [RouterLink],
  templateUrl: './accounts.html',
  styleUrls: ['../dialog-page/dialog-page.css', './accounts.css'],
})
export class Accounts implements OnInit, OnDestroy {
  private poll?: ReturnType<typeof setInterval>;
  private readonly api = inject(AccountApi);

  accounts = signal<Account[]>([]);
  roles = signal<Role[]>([]);
  selectedId = signal<number | null>(null);
  adding = signal(false);
  error = signal('');

  selected = computed(() => this.accounts().find(account => account.id === this.selectedId()) ?? null);

  ngOnInit(): void {
    this.refresh();
  }

  ngOnDestroy(): void {
    clearInterval(this.poll);
  }

  refresh(): void {
    this.error.set('');
    this.api.list().subscribe({
      next: (list) => this.accounts.set(list),
      error: () => this.error.set('Could not load the accounts.'),
    });
    this.api.roles().subscribe({
      next: (list) => this.roles.set(list),
      error: () => this.error.set('Could not load the roles.'),
    });
  }

  select(account: Account): void {
    this.selectedId.set(account.id);
    this.adding.set(false);
  }

  toggleAdding(): void {
    this.adding.set(!this.adding());
  }

  availableRoles(account: Account): Role[] {
    return this.roles().filter(role => !account.roles.some(assigned => assigned.id === role.id));
  }

  addRole(account: Account, roleId: string): void {
    if (!roleId) {
      return;
    }
    this.error.set('');
    this.adding.set(false);
    this.api.addRole(account.id, Number(roleId)).subscribe({
      next: (updated) => this.replace(updated),
      error: (err) => this.error.set(err.error?.detail ?? err.error?.message ?? 'Add role failed (status ' + err.status + ')'),
    });
  }

  removeRole(account: Account, role: Role): void {
    if (!confirm('Remove role ' + role.name + ' from ' + account.username + '?')) {
      return;
    }
    this.error.set('');
    this.api.removeRole(account.id, role.id).subscribe({
      next: (updated) => this.replace(updated),
      error: (err) => this.error.set(err.error?.detail ?? err.error?.message ?? 'Remove role failed (status ' + err.status + ')'),
    });
  }

  private replace(updated: Account): void {
    this.accounts.set(this.accounts().map(account => account.id === updated.id ? updated : account));
  }

  deleteAccount(account: Account): void {
    if (!confirm('Delete account ' + account.username + '?')) {
      return;
    }

    this.error.set('');
    this.api.delete(account.id).subscribe({
      next: () => {
        if (this.selectedId() === account.id) {
          this.selectedId.set(null);
        }
        this.refresh();
      },
      error: (err) => this.error.set(err.error?.detail ?? err.error?.message ?? 'Delete failed (status ' + err.status + ')'),
    });
  }
}
