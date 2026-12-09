import { useNavigate } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';
import { getDashboardPathForRole } from '../utils/validators';

export default function NotFoundPage() {
  const { user } = useAuth();
  const navigate = useNavigate();

  const targetPath = user ? getDashboardPathForRole(user.role) : '/login';

  return (
    <div className="center-screen">
      <div className="card" style={{ maxWidth: '480px', textAlign: 'center' }}>
        <div className="badge badge-warning" style={{ marginBottom: '0.75rem' }}>
          404 · Page Not Found
        </div>
        <h2 style={{ margin: '0 0 0.5rem' }}>We couldn&apos;t find that page</h2>
        <p style={{ color: 'var(--text-muted)', marginBottom: '1.25rem' }}>
          The MindHaven link you entered does not exist or may have moved.
        </p>
        <div className="actions-row" style={{ justifyContent: 'center' }}>
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => navigate(targetPath, { replace: true })}
          >
            {user ? 'Return to My Dashboard' : 'Go to Sign In'}
          </button>
        </div>
      </div>
    </div>
  );
}
