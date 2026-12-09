import { Component, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { SimulatorService } from '../simulator-service';
import { LogService } from '../../services/log';
import { OrderCheck } from '../models/order-check-model';

@Component({
  selector: 'app-sim-testing',
  styleUrl: './sim-testing.css',
  templateUrl: './sim-testing.html',
})
export class SimTesting {
  private log = inject(LogService);
  private service = inject(SimulatorService);

  statusMessage = signal('');
  isError = signal(false);
  orders = signal<OrderCheck[]>([]);
  ordersError = signal(false);
  selectedOrderId = signal('');
  statusFilter = signal(''); // gol = toate statusurile
  resultFilter = signal(''); // gol = toate rezultatele
  page = signal(0); // pagina curenta din tabelul de ordere, numarata de la 0
  readonly pageSize = 25;
  cleanMessage = signal('');
  showCleanConfirm = signal(false);

  // tabelul se reincarca la fiecare secunda, ca locatiile load unit-urilor sa fie la zi
  private ordersTimer: ReturnType<typeof setInterval> | undefined;

  ngOnInit(): void {
    this.loadOrders();
    this.ordersTimer = setInterval(() => this.loadOrders(), 1000);
  }

  ngOnDestroy(): void {
    clearInterval(this.ordersTimer);
  }

    // butonul Clean database doar deschide popup-ul de confirmare
  askCleanDatabase(): void {
    this.showCleanConfirm.set(true);
  }

  cancelCleanDatabase(): void {
    this.showCleanConfirm.set(false);
  }

  confirmCleanDatabase(): void {
    this.showCleanConfirm.set(false);
    this.log.action('TESTING Clean database');
    this.service.cleanDatabase().subscribe({
      next: (response) => {
        this.cleanMessage.set(response.message);
        this.loadOrders();
      },
      error: (err: HttpErrorResponse) => this.cleanMessage.set(err.error?.detail ?? err.error?.message
        ?? 'The database could not be cleaned.'),
    });
  }

  loadOrders(): void {
    this.service.checkRetrievalOrders().subscribe({
      next: response => {
        this.orders.set(response);
        this.ordersError.set(false);
      },
      error: () => this.ordersError.set(true)
    });
  }

  // orderele care trec de ambele filtre
  filteredOrders(): OrderCheck[] {
    const result: OrderCheck[] = [];
    for (const order of this.orders()) {
      const statusOk = this.statusFilter() === '' || order.status === this.statusFilter();
      const resultOk = this.resultFilter() === '' || order.result === this.resultFilter();
      if (statusOk && resultOk) {
        result.push(order);
      }
    }
    return result;
  }

  // numarul de pagini pentru orderele filtrate, cel putin una
  pageCount(): number {
    return Math.max(1, Math.ceil(this.filteredOrders().length / this.pageSize));
  }

  // pagina curenta, adusa in limite daca lista s-a micsorat (de ex. dupa Clean database)
  currentPage(): number {
    return Math.min(this.page(), this.pageCount() - 1);
  }

  // orderele de pe pagina curenta, in ordinea sosirii (cel mai vechi primul)
  pagedOrders(): OrderCheck[] {
    const start = this.currentPage() * this.pageSize;
    return this.filteredOrders().slice(start, start + this.pageSize);
  }

  previousPage(): void {
    if (this.currentPage() > 0) {
      this.page.set(this.currentPage() - 1);
    }
  }

  nextPage(): void {
    if (this.currentPage() < this.pageCount() - 1) {
      this.page.set(this.currentPage() + 1);
    }
  }

  select(order: OrderCheck): void {
    this.selectedOrderId.set(order.orderId);
  }

  // orderul selectat, cautat din nou dupa fiecare reincarcare a tabelului
  selectedOrder(): OrderCheck | null {
    for (const order of this.orders()) {
      if (order.orderId === this.selectedOrderId()) {
        return order;
      }
    }
    return null;
  }

  missingArticles(order: OrderCheck): number {
    let count = 0;
    for (const line of order.lines) {
      if (line.missing > 0) {
        count++;
      }
    }
    return count;
  }

  countByResult(result: string): number {
    let count = 0;
    for (const order of this.orders()) {
      if (order.result === result) {
        count++;
      }
    }
    return count;
  }

  createReceivingOrder(): void {
    this.log.action('User created a test receiving order file');
    this.service.createReceivingOrderFile().subscribe({
      next: response => this.showSuccess(`${response.fileName} created in host/in`),
      error: (err: HttpErrorResponse) => this.showError(err)
    });
  }

  createRetrievalOrder(): void {
    this.log.action('User created a test retrieval order file');
    this.service.createRetrievalOrderFile().subscribe({
      next: response => this.showSuccess(`${response.fileName} created in host/out`),
      error: (err: HttpErrorResponse) => this.showError(err)
    });
  }

  private showSuccess(message: string): void {
    this.isError.set(false);
    this.statusMessage.set(message);
  }

  private showError(err: HttpErrorResponse): void {
    this.isError.set(true);
    this.statusMessage.set(err.error?.message ?? 'File could not be created');
  }
}
