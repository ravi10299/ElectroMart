import { Injectable } from '@angular/core';

import type { Report, Sheet } from '../models/report.model';

@Injectable({
  providedIn: 'root',
})
export class ReportExportService {
  private name(report: Report): string {
    return 'ElectroMart_' + report.from + '_' + report.to;
  }

  private period(report: Report, sheet: Sheet): string {
    return sheet.title.endsWith('- current')
      ? 'Current snapshot · not date filtered'
      : report.from + ' to ' + report.to;
  }

  async excel(report: Report) {
    const lib = await import('exceljs');

    const excel = lib.default ?? lib;

    const book = new excel.Workbook();

    for (const sheet of report.sheets) {
      const worksheet = book.addWorksheet(sheet.title);

      worksheet.views = [
        {
          state: 'frozen',
          ySplit: 4,
        },
      ];

      worksheet.addRow(['ElectroMart | ' + sheet.title]);

      worksheet.addRow([this.period(report, sheet)]);

      worksheet.addRow([sheet === report.sheets[0] ? report.costNote : '']);

      worksheet.addRow(sheet.columns);

      worksheet.addRows(sheet.rows);

      worksheet.getRow(1).font = {
        bold: true,

        size: 15,
      };

      worksheet.getRow(4).eachCell((cell) => {
        cell.font = {
          bold: true,

          color: {
            argb: 'FFFFFFFF',
          },
        };

        cell.fill = {
          type: 'pattern',

          pattern: 'solid',

          fgColor: {
            argb: 'FF174675',
          },
        };
      });

      sheet.columns.forEach((label, index) => {
        const column = worksheet.getColumn(index + 1);

        column.width = index === 0 ? 35 : 22;

        if (label.endsWith('INR')) {
          column.numFmt = '#,##0.00';
        }
      });

      worksheet.autoFilter = {
        from: {
          row: 4,

          column: 1,
        },

        to: {
          row: 4,

          column: sheet.columns.length,
        },
      };
    }

    const buffer = await book.xlsx.writeBuffer();

    const anchor = document.createElement('a');

    anchor.href = URL.createObjectURL(
      new Blob(
        [buffer],

        {
          type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        },
      ),
    );

    anchor.download = this.name(report) + '.xlsx';

    anchor.click();

    setTimeout(() => {
      URL.revokeObjectURL(anchor.href);
    }, 30000);
  }

  async pdf(report: Report) {
    const hasUnicode = report.sheets.some((sheet) =>
      sheet.rows.some((row) => row.some((value) => /[^\x20-\x7E]/.test(String(value)))),
    );

    if (hasUnicode) {
      this.printUnicode(report);

      return;
    }

    const { jsPDF } = await import('jspdf');

    const { autoTable } = await import('jspdf-autotable');

    const doc = new jsPDF({
      orientation: 'landscape',

      format: 'a4',
    });

    for (const sheet of report.sheets) {
      if (sheet !== report.sheets[0]) {
        doc.addPage();
      }

      doc.setFontSize(16);

      doc.text(
        'ElectroMart | ' + sheet.title,

        14,

        16,
      );

      doc.setFontSize(10);

      doc.text(
        this.period(report, sheet),

        14,

        23,
      );

      if (sheet === report.sheets[0]) {
        doc.text(
          report.costNote,

          14,

          29,
        );
      }

      autoTable(doc, {
        startY: 34,

        head: [sheet.columns],

        body: sheet.rows.map((row) =>
          row.map((value, index) =>
            sheet.columns[index].endsWith('INR') ? Number(value).toFixed(2) : String(value),
          ),
        ),

        headStyles: {
          fillColor: [23, 70, 117],
        },

        styles: {
          fontSize: 9,
        },
      });
    }

    doc.save(this.name(report) + '.pdf');
  }

  private printUnicode(report: Report) {
    const tab = window.open('', '_blank');

    if (!tab) {
      throw new Error('Allow pop-ups for Save as PDF.');
    }

    const documentRef = tab.document;

    documentRef.title = this.name(report);

    const style = documentRef.createElement('style');

    style.textContent = `

      @page {
        size: A4 landscape;
      }

      body {
        font: 13px sans-serif;
      }

      section + section {
        break-before: page;
      }

      table {
        width: 100%;
        border-collapse: collapse;
      }

      td, th {
        padding: 5px;
        border: 1px solid #ccc;
        text-align: left;
      }

    `;

    documentRef.head.append(style);

    for (const sheet of report.sheets) {
      const section = documentRef.createElement('section');

      const heading = documentRef.createElement('h2');

      heading.textContent = 'ElectroMart | ' + sheet.title;

      section.append(
        heading,

        this.period(report, sheet),
      );

      if (sheet === report.sheets[0]) {
        section.append(' · ' + report.costNote);
      }

      const table = documentRef.createElement('table');

      const head = table.createTHead().insertRow();

      for (const name of sheet.columns) {
        head.insertCell().textContent = name;
      }

      const body = table.createTBody();

      for (const row of sheet.rows) {
        const tr = body.insertRow();

        for (const value of row) {
          tr.insertCell().textContent = String(value);
        }
      }

      section.append(table);

      documentRef.body.append(section);
    }

    tab.print();
  }
}
