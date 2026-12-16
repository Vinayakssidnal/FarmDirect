import { useEffect, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { apiErrorMessage, subscribeNotices, type AppNotice } from '../notifications';

export default function ToastViewport() {
  const [notices, setNotices] = useState<AppNotice[]>([]);
  const navigate = useNavigate();
  const location = useLocation();

  useEffect(() => subscribeNotices(notice => {
    setNotices(current => [...current, notice]);
    window.setTimeout(() => setNotices(current => current.filter(item => item.id !== notice.id)), 4500);
    if (notice.message === apiErrorMessage(401) && notice.redirectToLogin && !['/login', '/register'].includes(location.pathname)) {
      navigate(`/login?next=${encodeURIComponent(location.pathname + location.search)}`, { replace: true });
    }
  }), [location.pathname, location.search, navigate]);

  return <div className="toast-stack" aria-live="polite" aria-atomic="false">
    {notices.map(notice => <div className={`app-toast ${notice.kind}`} role="status" key={notice.id}>{notice.message}</div>)}
  </div>;
}
