import { routes } from './app.routes';
import { adminGuard, authGuard } from './core/guards/auth.guards';

describe('USR-07 detail route', () => {
  it('adds the detail route to the protected main application and preserves the list', () => {
    const main = routes.find(route => route.children?.some(child => child.path === 'admin/users'));
    expect(main?.canActivateChild).toContain(authGuard);
    expect(main?.children?.find(child => child.path === 'admin/users')?.canActivate).toContain(adminGuard);
    const detail = main?.children?.find(child => child.path === 'admin/users/:id');
    expect(detail?.canActivate).toContain(adminGuard);
    expect(detail?.runGuardsAndResolvers).toBe('always');
    expect(detail?.loadComponent).toBeTypeOf('function');
  });
});
