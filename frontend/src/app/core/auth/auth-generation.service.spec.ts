import { AuthGenerationService } from './auth-generation.service';

describe('AuthGenerationService', () => {
  const key = 'bookedmr.auth.generation';

  let service: AuthGenerationService;

  beforeEach(() => {
    localStorage.removeItem(key);
    service = new AuthGenerationService();
  });

  afterEach(() => {
    localStorage.removeItem(key);
  });

  it('should reject an uninitialized generation', () => {
    expect(service.isCurrent()).toBe(false);
  });

  it('should create and store a generation', () => {
    const generation = service.begin();

    expect(localStorage.getItem(key)).toBe(generation);
    expect(service.capture()).toBe(generation);
    expect(service.isCurrent()).toBe(true);
  });

  it('should generate a new marker', () => {
    const previous = service.begin();
    const current = service.begin();

    expect(current).not.toBe(previous);
    expect(service.isCurrent(previous)).toBe(false);
  });

  it('should detect changes from another tab', () => {
    service.begin();

    localStorage.setItem(key, crypto.randomUUID());

    expect(service.isCurrent()).toBe(false);
  });

  it('should detect a removed marker', () => {
    service.begin();

    localStorage.removeItem(key);

    expect(service.isCurrent()).toBe(false);
  });

  it('should clear local state without changing storage', () => {
    const generation = service.begin();

    service.clearLocal();

    expect(service.capture()).toBeNull();
    expect(service.isCurrent()).toBe(false);
    expect(localStorage.getItem(key)).toBe(generation);
  });

  it('should invalidate the current generation', () => {
    const generation = service.begin();

    service.invalidate();

    expect(service.isCurrent()).toBe(false);
    expect(service.capture()).toBeNull();
    expect(localStorage.getItem(key)).not.toBe(generation);
  });

  it('should not invalidate a newer generation', () => {
    service.begin();

    const newerGeneration = crypto.randomUUID();

    localStorage.setItem(key, newerGeneration);

    service.invalidate();

    expect(localStorage.getItem(key)).toBe(newerGeneration);
    expect(service.capture()).toBeNull();
  });
});