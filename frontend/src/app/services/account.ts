import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../api.config';

export interface Role {
    id: number;
    name: string;
}

export interface Account {
    id: number;
    username: string;
    online: boolean;
    roles: Role[];
}

@Injectable({ providedIn: 'root' })
export class AccountApi {
    private readonly http = inject(HttpClient);
    private readonly url = `${API_BASE_URL}/accounts`;

    list(): Observable<Account[]> {
        return this.http.get<Account[]>(this.url);
    }

    create(username: string, password: string): Observable<Account> {
        return this.http.post<Account>(this.url, { username, password });
    }

    delete(id: number): Observable<void> {
        return this.http.delete<void>(`${this.url}/${id}`);
    }

    roles(): Observable<Role[]> {
        return this.http.get<Role[]>(`${this.url}/roles`);
    }

    addRole(id: number, roleId: number): Observable<Account> {
        return this.http.post<Account>(`${this.url}/${id}/roles/${roleId}`, {});
    }

    removeRole(id: number, roleId: number): Observable<Account> {
        return this.http.delete<Account>(`${this.url}/${id}/roles/${roleId}`);
    }
}
