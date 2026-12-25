import { Component, ChangeDetectionStrategy } from '@angular/core';
import { RouterLink } from '@angular/router';
import { OperatingHoursPanel } from '../../components/operating-hours-panel/operating-hours-panel';

@Component({
  selector: 'app-operating-hours',
  imports: [RouterLink, OperatingHoursPanel],
  templateUrl: './operating-hours.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OperatingHoursPage {}
