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
    this.log.action('QC PASSED');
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
    return items.length > 0 && items.every(missingItem => this.isValidMissingItem(missingItem));
  }

  reportMissingItems(): void {
    const missingQuantityByArticle = this.buildMissingQuantityByArticle();
    this.log.action('MISSING ITEMS: ' + JSON.stringify(missingQuantityByArticle));
    this.closeMissingItems();
  }

  private isValidMissingItem(missingItem: MissingItem): boolean {
    const quantity = Number(missingItem.quantity);
    return missingItem.item.trim() !== '' && missingItem.quantity !== '' && Number.isInteger(quantity) && quantity > 0;
  }

  private buildMissingQuantityByArticle(): Record<string, number> {
    const missingQuantityByArticle: Record<string, number> = {};
    for (const missingItem of this.missingItems()) {
      const article = missingItem.item.trim();
      missingQuantityByArticle[article] = (missingQuantityByArticle[article] ?? 0) + Number(missingItem.quantity);
    }
    return missingQuantityByArticle;
  }
}
