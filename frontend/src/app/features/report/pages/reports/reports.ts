import { Component, signal } from '@angular/core';

import { FormsModule } from '@angular/forms';

import { RouterLink } from '@angular/router';

import { OperationsService } from '../../../../core/services/operations.service';

import { ReportExportService } from '../../services/report-export.service';

import type { Cell, Report } from '../../models/report.model';

@Component({
  selector: 'app-reports',

  standalone: true,

  imports: [FormsModule, RouterLink],

  providers: [OperationsService],

  templateUrl: './reports.html',

  styleUrl: './reports.scss',
})
export class Reports {
  today = new Date().toLocaleDateString(
    'sv-SE',

    {
      timeZone: 'Asia/Kolkata',
    },
  );

  from = this.today.slice(0, 7) + '-01';

  to = this.today;

  report = signal<Report | null>(null);

  exporting = signal(false);

  tab = signal(0);

  page = signal(0);

  size = 15;

  private money = new Intl.NumberFormat(
    'en-IN',

    {
      style: 'currency',
      currency: 'INR',
    },
  );

  constructor(
    public api: OperationsService,

    private files: ReportExportService,
  ) {}

  ngOnInit() {
    this.load();
  }

  preset(todayOnly: boolean) {
    this.to = this.today;

    this.from = todayOnly ? this.today : this.today.slice(0, 7) + '-01';

    this.load();
  }

  async load() {
    if (this.api.busy()) {
      return;
    }

    this.report.set(null);

    if (
      !this.from ||
      !this.to ||
      this.from > this.to ||
      Date.parse(this.to) - Date.parse(this.from) >= 366 * 86400000
    ) {
      this.api.error.set('Select a valid range of up to 366 days.');

      return;
    }

    this.select(0);

    const result = await this.api.call<Report>('/reports?from=' + this.from + '&to=' + this.to);

    this.report.set(result);
  }

  select(index: number) {
    this.tab.set(index);

    this.page.set(0);
  }

  inr(value: Cell): string {
    return this.money.format(Number(value));
  }

  width(value: Cell, rows: Cell[][]): number {
    const peak = Math.max(
      1,

      ...rows.map((row) => Math.abs(Number(row[4]))),
    );

    return (100 * Math.abs(Number(value))) / peak;
  }

  async download(format: 'excel' | 'pdf') {
    const report = this.report();

    if (!report || this.exporting()) {
      return;
    }

    this.exporting.set(true);

    this.api.error.set('');

    try {
      await this.files[format](report);
    } catch (error) {
      this.api.error.set(error instanceof Error ? error.message : 'Export failed');
    } finally {
      this.exporting.set(false);
    }
  }
}
