import { Component, inject } from '@angular/core';
import { LogService } from '../services/log';

@Component({
  imports: [],
  selector: 'app-quality-check',
  styleUrl: './quality-check.css',
  templateUrl: './quality-check.html',
})
export class QualityCheck {
  private readonly log = inject(LogService);

  onCancel(): void {
    this.log.action('CANCEL');
    history.back();
  }

  onQcPassed(): void {
  }

  onMissingItems(): void {
  }
}
