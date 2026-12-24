import { Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class AuthGenerationService {
  private readonly storageKey =
    'bookedmr.auth.generation';

  private currentGeneration: string | null = null;

  begin(): string {
    const generation = crypto.randomUUID();

    localStorage.setItem(
      this.storageKey,
      generation,
    );

    this.currentGeneration = generation;

    return generation;
  }

  // A login in progress must never make the previous cookie restorable.
  prepareLogin(): string {
    localStorage.removeItem(this.storageKey);
    this.currentGeneration = crypto.randomUUID();
    return this.currentGeneration;
  }

  isPendingLogin(marker: string): boolean {
    return this.currentGeneration === marker && this.sharedMarker() === null;
  }

  resume(): boolean {
    const marker = this.sharedMarker();
    if (this.currentGeneration || !marker ||
        !/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/i.test(marker)) {
      return false;
    }
    this.currentGeneration = marker;
    return true;
  }

  capture(): string | null {
    return this.currentGeneration;
  }

  sharedMarker(): string | null {
    return localStorage.getItem(this.storageKey);
  }

  isCurrent(
    generation = this.currentGeneration,
  ): boolean {
    if (!generation) {
      return false;
    }

    try {
      return (
        this.currentGeneration === generation &&
        this.sharedMarker() === generation
      );
    } catch {
      return false;
    }
  }

  clearLocal(): void {
    this.currentGeneration = null;
  }

  invalidate(): void {
    try {
      if (this.isCurrent()) {
        localStorage.removeItem(this.storageKey);
      }
    } finally {
      this.clearLocal();
    }
  }
}