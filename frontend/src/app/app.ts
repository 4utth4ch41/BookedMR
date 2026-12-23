import { Component, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import {
  LucideCalendarDays,
  LucideCalendarCheck,
} from '@lucide/angular';

@Component({
  selector: 'app-root',
  imports: [
    RouterOutlet,
    LucideCalendarDays,
    LucideCalendarCheck,
  ],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  protected readonly title = signal('bookedmr-frontend');
}
