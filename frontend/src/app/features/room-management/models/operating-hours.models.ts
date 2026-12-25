export type DayOfWeek = 1 | 2 | 3 | 4 | 5 | 6 | 7;

export type HoursSource =
  | 'GLOBAL'
  | 'ROOM_OVERRIDE'
  | 'UNCONFIGURED';

export interface OperatingHours {
  dayOfWeek: DayOfWeek;
  openTime: string | null;
  closeTime: string | null;
  closed: boolean;
  source: HoursSource;
}

export type OperatingHoursPayload =
  | {
      closed: true;
      openTime: null;
      closeTime: null;
    }
  | {
      closed: false;
      openTime: string;
      closeTime: string;
    };

export const WEEKDAYS: ReadonlyArray<{
  value: DayOfWeek;
  label: string;
}> = [
  { value: 1, label: 'วันจันทร์' },
  { value: 2, label: 'วันอังคาร' },
  { value: 3, label: 'วันพุธ' },
  { value: 4, label: 'วันพฤหัสบดี' },
  { value: 5, label: 'วันศุกร์' },
  { value: 6, label: 'วันเสาร์' },
  { value: 7, label: 'วันอาทิตย์' },
];
