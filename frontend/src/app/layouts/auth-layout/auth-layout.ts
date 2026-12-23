import {
  ChangeDetectionStrategy,
  Component,
} from '@angular/core';

import { RouterOutlet } from '@angular/router';
import { LucideCalendarDays } from '@lucide/angular';

@Component({
  selector: 'app-auth-layout',
  imports: [
    RouterOutlet,
    LucideCalendarDays,
  ],
  templateUrl: './auth-layout.html',
  styleUrl: './auth-layout.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuthLayout {
  protected readonly calendarSlots = [
    false, false, false, false, false,
    false, true,  true,  false, false,
    false, false, true,  true,  false,
    false, false, false, false, false,
  ];
}
