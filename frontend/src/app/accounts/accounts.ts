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
  }

  hasRole(account: Account, role: Role): boolean {
    for (const assigned of account.roles) {
      if (assigned.id === role.id) {
        return true;
      }
    }
    return false;
  }

  // la fiecare bifa se trimite lista completa de roluri a contului
  toggleRole(account: Account, role: Role, box: HTMLInputElement): void {
    const roleIds: number[] = [];
    for (const assigned of account.roles) {
      if (assigned.id !== role.id) {
        roleIds.push(assigned.id);
      }
    }
    if (box.checked) {
      roleIds.push(role.id);
    }
    this.error.set('');
    this.api.setRoles(account.id, roleIds).subscribe({
      next: (updated) => this.replace(updated),
      error: (err) => {
        box.checked = !box.checked; // bifa revine cum era, rolurile nu s-au schimbat
        this.error.set(err.error?.detail ?? err.error?.message ?? 'Saving roles failed (status ' + err.status + ')');
      },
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
