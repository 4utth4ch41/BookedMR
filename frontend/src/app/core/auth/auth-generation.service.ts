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
        localStorage.setItem(
          this.storageKey,
          crypto.randomUUID(),
        );
      }
    } finally {
      this.clearLocal();
    }
  }
}