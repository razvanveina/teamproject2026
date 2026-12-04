import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { API_BASE_URL } from '../api.config';

export interface QualityCheckStockItem {
    stockItemId: number;
    quantity: number;
    packagingTypeId: number;
    retrievalOrderId: string | null;
}

export interface QualityCheckTote {
    barcode: string;
    stockItems: QualityCheckStockItem[];
}

@Injectable({ providedIn: 'root' })
export class QualityCheckApi {
    private http = inject(HttpClient);
}

