export interface AlertItem {
  key: string;

  kind: 'OUT' | 'LOW' | 'DUE';

  title: string;

  code: string;

  value: number;

  unit: string | null;

  threshold: number | null;

  billedOn: string | null;

  seen: boolean;
}

export interface AlertFeed {
  unread: number;

  items: AlertItem[];
}
