import { FormEvent, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { Leaf, Sprout } from 'lucide-react';
import { api, getTokenClaims } from '../api';
import { notify } from '../notifications';

export default function AuthPage({ mode }: { mode: 'login' | 'register' }) {
  const [params] = useSearchParams(); const navigate = useNavigate();
  const [role,setRole]=useState<'CONSUMER'|'FARMER'>('CONSUMER'); const [error,setError]=useState(''); const [busy,setBusy]=useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError(''); setBusy(true);
    const form = new FormData(event.currentTarget); const email=String(form.get('email')); const password=String(form.get('password'));
    try {
      const auth = mode==='login' ? await api.post('/auth/login',{email,password}) : await api.post('/auth/register',{email,password,role});
      localStorage.setItem('farmdirect-token',auth.data.accessToken);
      if(mode==='register') {
        const profile=role==='CONSUMER'
          ? await api.post('/consumers',{name:form.get('name'),email,phone:form.get('phone'),address:form.get('address'),city:form.get('city')})
          : await api.post('/farmers',{name:form.get('name'),phone:form.get('phone'),village:form.get('village'),district:form.get('district'),farmType:form.get('farmType')});
        const linked=await api.post('/auth/profile',{profileId:profile.data.id});
        localStorage.setItem('farmdirect-token',linked.data.accessToken);
      }
      if (mode === 'login') notify('Login successful', 'success');
      const claims = getTokenClaims();
      const dashboard = claims ? '/dashboard' : '/';
      navigate(params.get('next') || dashboard);
    } catch (e: any) {
      const status = e.response?.status;
      setError(status === 401 || status === 403 ? '' : mode === 'login' ? 'Login could not be completed. Check your details and try again.' : 'Registration could not be completed. Check the entered information.');
    }
    finally { setBusy(false); }
  }
  return <main className="auth-wrap"><div className="auth-card"><Link className="brand" to="/"><span className="brand-mark"><Sprout size={22}/></span>farm<span>direct</span></Link><span className="eyebrow">{mode==='login'?'WELCOME BACK':'JOIN THE LOCAL HARVEST'}</span><h1>{mode==='login'?'Good to see you.':'Grow with us.'}</h1><p>{mode==='login'?'Sign in to continue to your FarmDirect account.':'Create an account to shop local or bring your harvest to market.'}</p>
    <form onSubmit={submit}>{mode==='register'&&<><label>I am joining as<select value={role} onChange={e=>setRole(e.target.value as any)}><option value="CONSUMER">Consumer</option><option value="FARMER">Farmer</option></select></label><label>Full name<input required name="name"/></label></>}
      <label>Email<input required type="email" name="email" autoComplete="email"/></label><label>Password<input required type="password" name="password" minLength={8} autoComplete={mode==='login'?'current-password':'new-password'}/></label>
      {mode==='register'&&<><label>Phone (10 digits)<input required name="phone" pattern="[0-9]{10}"/></label>{role==='CONSUMER'?<><label>Delivery address<input required name="address"/></label><label>City<input required name="city"/></label></>:<><label>Village<input name="village"/></label><label>District<input required name="district"/></label><label>Farm type<input name="farmType" placeholder="e.g. ORGANIC"/></label></>}</>}
      {error&&<div className="auth-error">{error}</div>}<button className="primary auth-submit" disabled={busy}>{busy?'Please wait…':mode==='login'?'Sign in':'Create account'}</button></form>
    <div className="auth-switch">{mode==='login'?<>New to FarmDirect? <Link to="/register">Create an account</Link></>:<>Already have an account? <Link to="/login">Sign in</Link></>}</div><div className="auth-note"><Leaf size={15}/> {role==='FARMER'&&mode==='register'?'Listings are available after an admin verifies your farmer profile.':'Your account helps keep local food and local growers connected.'}</div></div><div className="auth-photo"><span>GROWN WITH CARE.<br/><i>SHARED WITH YOU.</i></span></div></main>
}
