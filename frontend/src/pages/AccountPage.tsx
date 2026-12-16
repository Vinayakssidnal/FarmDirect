import { FormEvent, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, getTokenClaims } from '../api';

type Farmer = { id:number; name:string; phone:string; village:string; district:string; farmType:string; verified:boolean; active:boolean; rating:number; ratingCount:number };
type Consumer = { id:number; name:string; email:string; phone:string; address:string; city:string };

export default function AccountPage() {
  const identity = getTokenClaims();
  const [profile, setProfile] = useState<Farmer | null>(null);
  const [consumer, setConsumer] = useState<Consumer | null>(null);
  const [loading, setLoading] = useState(identity?.role === 'FARMER' || identity?.role === 'CONSUMER');
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState('');

  useEffect(() => {
    let current = true;
    if (!identity?.profileId || !['FARMER', 'CONSUMER'].includes(identity.role)) return () => { current = false; };
    const request = identity.role === 'FARMER'
      ? api.get<Farmer>(`/farmers/${identity.profileId}`).then(response => { if (current) setProfile(response.data); })
      : api.get<Consumer>(`/consumers/${identity.profileId}`).then(response => { if (current) setConsumer(response.data); });
    request.catch((error: any) => { if (current && error.response?.status !== 401 && error.response?.status !== 403) setNotice('Could not load your profile. Please try again.'); })
      .finally(() => { if (current) setLoading(false); });
    return () => { current = false; };
  }, [identity?.role, identity?.profileId]);

  async function saveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!identity?.profileId) return;
    const values = new FormData(event.currentTarget);
    setBusy(true);
    setNotice('');
    try {
      const response = await api.put<Farmer>(`/farmers/${identity.profileId}`, {
        name: values.get('name'), phone: values.get('phone'), village: values.get('village'),
        district: values.get('district'), farmType: values.get('farmType'),
      });
      setProfile(response.data);
      setNotice('Farm profile saved.');
    } catch (error: any) {
      setNotice(error.response?.status === 401 || error.response?.status === 403 ? '' : error.response?.data?.message || 'Could not update the farm profile.');
    } finally { setBusy(false); }
  }

  async function saveConsumerProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!identity?.profileId) return;
    const values = new FormData(event.currentTarget);
    setBusy(true); setNotice('');
    try {
      const response = await api.put<Consumer>(`/consumers/${identity.profileId}`, {
        name: values.get('name'), email: values.get('email'), phone: values.get('phone'),
        address: values.get('address'), city: values.get('city'),
      });
      setConsumer(response.data); setNotice('Profile and delivery address updated.');
    } catch (error: any) {
      setNotice(error.response?.status === 401 || error.response?.status === 403 ? '' : error.response?.data?.message || 'Could not update your profile.');
    } finally { setBusy(false); }
  }

  if (identity?.role === 'ADMIN') return <main className="dash account-page"><span className="eyebrow">PERSONAL SETTINGS</span><h1>My Account</h1><section className="dash-panel account-summary"><span className="profile-avatar">{identity.sub.slice(0,1).toUpperCase()}</span><div><span className="eyebrow">ADMINISTRATOR</span><h2>{identity.sub}</h2><p>Administrator account · Role: ADMIN</p></div></section><p className="page-footnote">Account details are read from your authenticated identity. There are no editable administrator profile fields in the current service API.</p></main>;

  if (identity?.role === 'CONSUMER') return <main className="dash account-page"><span className="eyebrow">PERSONAL SETTINGS</span><h1>My Account</h1><p className="page-intro">Manage your contact details and delivery address.</p>
    {notice && <div className="notice" role="status">{notice}</div>}
    {loading ? <div className="empty" role="status">Loading profile…</div> : !consumer ? <div className="empty" role="alert">Consumer profile details are unavailable.</div> : <section className="dash-panel"><h2>Profile & delivery address</h2><form className="product-form" onSubmit={saveConsumerProfile}>
      <label>Name<input required name="name" defaultValue={consumer.name}/></label><label>Email<input type="email" name="email" value={consumer.email} readOnly/></label>
      <label>Phone<input required name="phone" defaultValue={consumer.phone||''}/></label><label>Delivery address<input required name="address" defaultValue={consumer.address||''}/></label>
      <label>City<input required name="city" defaultValue={consumer.city||''}/></label><button className="primary" disabled={busy}>{busy?'Saving…':'Save Profile & Address'}</button>
    </form></section>}
    <Link className="text-link" to="/dashboard">Back to dashboard</Link>
  </main>;

  if (identity?.role !== 'FARMER') return <main className="dash account-page"><h1>My Account</h1><p>Sign in to view your account.</p></main>;

  return <main className="dash account-page"><span className="eyebrow">YOUR FARM PROFILE</span><h1>My Account</h1><p className="page-intro">Keep your farm contact and location details current.</p>
    {notice && <div className="notice" role="status">{notice}</div>}
    {loading ? <div className="empty" role="status">Loading farm profile…</div> : !profile ? <div className="empty" role="alert">Farm profile details are unavailable.</div> : <>
      <div className="dash-stats account-stats"><div><small>VERIFICATION</small><b className={profile.verified?'status-good':'status-pending'}>{profile.verified?'Verified':'Pending review'}</b></div><div><small>FARM STATUS</small><b>{profile.active?'Active':'Inactive'}</b></div><div><small>FARM RATING</small><b>{Number(profile.rating||0).toFixed(1)} / 5</b></div><div><small>REVIEWS</small><b>{profile.ratingCount||0}</b></div></div>
      <section className="dash-panel"><h2>Farm contact & location</h2><form className="product-form" onSubmit={saveProfile}>
        <label>Farmer name<input required name="name" defaultValue={profile.name}/></label>
        <label>Phone<input required name="phone" defaultValue={profile.phone}/></label>
        <label>Village<input required name="village" defaultValue={profile.village}/></label>
        <label>District<input required name="district" defaultValue={profile.district}/></label>
        <label>Farm type<input required name="farmType" defaultValue={profile.farmType}/></label>
        <button className="primary" disabled={busy}>{busy?'Saving…':'Save farm profile'}</button>
      </form></section>
      <FarmerAuthorizationDemo/>
    </>}
    <Link className="text-link" to="/dashboard">Back to dashboard</Link>
  </main>;
}

function FarmerAuthorizationDemo() {
  async function tryAdminEndpoint() {
    try { await api.get('/orders/admin'); } catch { /* shared API notifications report the actual 403 */ }
  }
  return <section className="dash-panel"><h2>Authorization check</h2><p>Send a read-only request to an ADMIN-only endpoint to demonstrate role enforcement.</p><button className="mini-action" onClick={() => void tryAdminEndpoint()}>Test ADMIN-only access</button></section>;
}
