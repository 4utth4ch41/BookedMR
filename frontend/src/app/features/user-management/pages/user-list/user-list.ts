import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';

import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import {
  Subject,
  debounceTime,
  switchMap,
  catchError,
  EMPTY,
  tap,
} from 'rxjs';

import { UserApiService } from '../../services/user-api.service';

import {
  UserQuery,
  UserPage,
  UserStatus,
  UserSortField,
  SortDirection,
  USER_STATUS_LABELS,
} from '../../models/user.models';

import { UserRole } from '../../../../core/auth/models/auth.models';
import { getAuthErrorMessage } from '../../../../core/auth/auth-error';

function defaultQuery(): UserQuery {
  return {
    keyword: '',
    role: '',
    status: '',
    locked: null,
    page: 0,
    size: 10,
    sort: 'createdAt,desc',
  };
}

@Component({
  selector: 'app-user-list',
  imports: [DatePipe, RouterLink],
  templateUrl: './user-list.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserList {
  private readonly api = inject(UserApiService);
  private readonly destroyRef = inject(DestroyRef);

  private readonly requests = new Subject<UserQuery>();
  private readonly searchChanges = new Subject<void>();

  readonly query = signal<UserQuery>(defaultQuery());
  readonly result = signal<UserPage | null>(null);

  readonly loading = signal(true);
  readonly errorMessage = signal('');

  readonly statusLabels = USER_STATUS_LABELS;

  readonly users = computed(() => this.result()?.content ?? []);
  readonly totalElements = computed(() => this.result()?.totalElements ?? 0);
  readonly totalPages = computed(() => this.result()?.totalPages ?? 0);

  readonly pageNumbers = computed(() => {
    const current = this.result()?.page ?? 0;
    const total = this.totalPages();

    const start = Math.max(
      0,
      Math.min(current - 2, total - 5),
    );

    return Array.from(
      { length: Math.min(5, total) },
      (_, index) => start + index,
    );
  });

  constructor() {
    this.requests.pipe(
      tap(() => {
        this.loading.set(true);
        this.errorMessage.set('');
        this.result.set(null);
      }),
      switchMap(query =>
        this.api.getUsers(query).pipe(
          catchError(error => {
            this.errorMessage.set(getAuthErrorMessage(error));
            this.loading.set(false);
            return EMPTY;
          }),
        ),
      ),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(result => {
      this.result.set(result);
      this.loading.set(false);
    });

    this.searchChanges.pipe(
      debounceTime(300),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(() => this.reload());

    this.reload();
  }

  reload(): void {
    this.requests.next({ ...this.query() });
  }

  search(value: string): void {
    this.query.update(q => ({
      ...q,
      keyword: value,
      page: 0,
    }));

    this.searchChanges.next();
  }

  setRole(value: string): void {
    this.updateQuery({ role: value as UserRole | '' });
  }

  setStatus(value: string): void {
    this.updateQuery({ status: value as UserStatus | '' });
  }

  setLocked(value: string): void {
    this.updateQuery({
      locked: value === '' ? null : value === 'true',
    });
  }

  setSize(value: string): void {
    this.updateQuery({ size: Number(value) });
  }

  setSort(value: string): void {
    this.updateQuery({
      sort: value as `${UserSortField},${SortDirection}`,
    });
  }

  clearFilters(): void {
    this.query.set(defaultQuery());
    this.reload();
  }

  goToPage(page: number): void {
    if (
      this.loading() ||
      page < 0 ||
      page >= this.totalPages()
    ) {
      return;
    }

    this.query.update(q => ({ ...q, page }));
    this.reload();
  }

  private updateQuery(update: Partial<UserQuery>): void {
    this.query.update(q => ({
      ...q,
      ...update,
      page: 0,
    }));

    this.reload();
  }

  statusClass(status: UserStatus): string {
    switch (status) {
      case 'ACTIVE':
        return 'bg-success-light text-success';
      case 'PENDING_ACTIVATION':
        return 'bg-warning-light text-warning';
      case 'SUSPENDED':
        return 'bg-danger-light text-danger';
      case 'INACTIVE':
        return 'bg-background text-text-secondary';
    }
  }
}
