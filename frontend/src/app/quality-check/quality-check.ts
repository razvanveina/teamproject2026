import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { LogService } from '../services/log';
import { QualityCheckApi, QualityCheckTote } from '../services/quality-check-service';

interface MissingItem {
  item: string;
  quantity: string;
}

@Component({
  imports: [],
  selector: 'app-quality-check',
  styleUrl: './quality-check.css',
  templateUrl: './quality-check.html',
})
export class QualityCheck implements OnInit, OnDestroy {
  private readonly api = inject(QualityCheckApi);
  private readonly log = inject(LogService);
  private toteChecker: any;

  tote = signal<QualityCheckTote | null>(null);
  isMissingItemsOpen = signal(false);
  missingItems = signal<MissingItem[]>([]);
  hasReportedMissingItems = signal(false);

  ngOnInit(): void {
    this.refreshTote();
    this.toteChecker = setInterval(() => this.refreshTote(), 1000);
  }

  ngOnDestroy(): void {
    clearInterval(this.toteChecker);
  }

  refreshTote(): void {
    this.api.getToteAtQualityCheck().subscribe({
      next: tote => {
        if (tote?.barcode !== this.tote()?.barcode) {
          this.hasReportedMissingItems.set(false);
        }
        if (tote !== null && tote.barcode !== this.tote()?.barcode) {
          this.log.action('QC: tote ' + tote.barcode + ' arrived at QC');
        }
        this.tote.set(tote);
      },
    });
  }

  onCancel(): void {
    this.log.action('CANCEL');
    history.back();
  }

  onQcPassed(): void {
    this.log.action('QC PASSED ' + this.tote()?.barcode);
    this.api.confirm().subscribe();
  }

  onMissingItems(): void {
    this.missingItems.set([{ item: '', quantity: '' }]);
    this.isMissingItemsOpen.set(true);
  }

  closeMissingItems(): void {
    this.isMissingItemsOpen.set(false);
  }

  addMissingItem(): void {
    this.missingItems.update(items => [...items, { item: '', quantity: '' }]);
  }

  removeMissingItem(index: number): void {
    this.missingItems.update(items => items.filter((_, itemIndex) => itemIndex !== index));
  }

  updateMissingItem(index: number, field: keyof MissingItem, value: string): void {
    this.missingItems.update(items =>
      items.map((missingItem, itemIndex) => (itemIndex === index ? { ...missingItem, [field]: value } : missingItem)),
    );
  }

  canReportMissingItems(): boolean {
    const items = this.missingItems();
    return items.length > 0 && items.every(missingItem => this.isValidMissingItem(missingItem)) && !this.hasMoreMissingThanInTote();
  }

  hasMoreMissingThanInTote(): boolean {
    const quantityDifferenceByStockItemId = this.buildQuantityDifferenceByStockItemId();
    return this.tote()?.stockItems.some(stockItem => -(quantityDifferenceByStockItemId[stockItem.stockItemId] ?? 0) > stockItem.quantity) ?? false;
  }

  reportMissingItems(): void {
    const quantityDifferenceByStockItemId = this.buildQuantityDifferenceByStockItemId();
    this.log.action('MISSING ITEMS ' + this.tote()?.barcode + ': ' + JSON.stringify(quantityDifferenceByStockItemId));
    this.api.reportMissingItems(quantityDifferenceByStockItemId).subscribe({
      next: () => this.hasReportedMissingItems.set(true),
    });
    this.closeMissingItems();
  }

  private isValidMissingItem(missingItem: MissingItem): boolean {
    const quantity = Number(missingItem.quantity);
    const isStockItemInTote = this.tote()?.stockItems.some(stockItem => String(stockItem.stockItemId) === missingItem.item.trim()) ?? false;
    return isStockItemInTote && missingItem.quantity !== '' && Number.isInteger(quantity) && quantity > 0;
  }

  private buildQuantityDifferenceByStockItemId(): Record<number, number> {
    const quantityDifferenceByStockItemId: Record<number, number> = {};
    for (const missingItem of this.missingItems()) {
      const stockItemId = Number(missingItem.item.trim());
      quantityDifferenceByStockItemId[stockItemId] = (quantityDifferenceByStockItemId[stockItemId] ?? 0) - Number(missingItem.quantity);
    }
    return quantityDifferenceByStockItemId;
  }
}
