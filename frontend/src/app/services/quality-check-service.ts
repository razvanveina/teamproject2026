import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../api.config';

export interface QualityCheckStockItem {
    stockItemId: number;
    articleDescription: string;
    quantity: number;
    packagingTypeName: string;
    reservationId: number | null;
    retrievalOrderId: string | null;
}

export interface QualityCheckTote {
    barcode: string;
    stockItems: QualityCheckStockItem[];
}

@Injectable({ providedIn: 'root' })
export class QualityCheckApi {
    private http = inject(HttpClient);

    getToteAtQualityCheck(): Observable<QualityCheckTote | null> {
        return this.http.get<QualityCheckTote | null>(API_BASE_URL + '/quality-check');
    }

    confirm(): Observable<void> {
        return this.http.post<void>(API_BASE_URL + '/quality-check/confirm', {});
    }

    reportDifferences(quantityDifferenceByStockItemId: Record<number, number>): Observable<void> {
        return this.http.post<void>(API_BASE_URL + '/quality-check/differences', quantityDifferenceByStockItemId);
    }
}
