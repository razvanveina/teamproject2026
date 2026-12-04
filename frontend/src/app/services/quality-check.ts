import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../api.config';

@Injectable({ providedIn: 'root' })
export class QualityCheckApi {
    private http = inject(HttpClient);

    getToteAtQualityCheck(): Observable<any> {
        return this.http.get<any>(API_BASE_URL + '/quality-check/tote');
    }
}
