import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { ArrowRight, Leaf, Menu, Search, ShoppingBasket, Sprout, Truck, X } from 'lucide-react';
import { api, getTokenClaims } from '../api';
import '../marketplace.css';
import AuthPage from './AuthPage';
import Dashboard from './Dashboard';
import AccountPage from './AccountPage';
import SystemDemoPage from './SystemDemoPage';
import ToastViewport from '../components/ToastViewport';
import ProductDetail from './ProductDetail';
import type { Product } from '../types';

type CartItem = { product: Product; quantity: number };
type NavItem = { label: string; to: string };

function createIdempotencyKey() {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
}

function App() {
  const [products, setProducts] = useState<Product[]>([]);
  const [cart, setCart] = useState<CartItem[]>([]);
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState('All');
  const [notice, setNotice] = useState('');
  const [loadingProducts, setLoadingProducts] = useState(true);
  const [busy, setBusy] = useState(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const idempotencyKey = useRef(createIdempotencyKey());
  const identity = getTokenClaims();
  const consumerId = identity?.role === 'CONSUMER' ? identity.profileId : undefined;
  const navigate = useNavigate();
  const location = useLocation();

  useEffect(() => {
    let current = true;
    setLoadingProducts(true);
    api.get<Product[]>('/products')
      .then(response => {
        if (current && Array.isArray(response.data)) {
          setProducts(response.data);
          setNotice('');
        }
      })
      .catch(() => { if (current) setNotice('Could not load the marketplace. Please try again.'); })
      .finally(() => { if (current) setLoadingProducts(false); });
    return () => { current = false; };
  }, [location.pathname]);

  const categories = useMemo(() => ['All', ...new Set(products.map(product => product.category))], [products]);
  const visible = products.filter(product => product.status === 'AVAILABLE' && product.availableQty > 0 &&
    (category === 'All' || product.category === category) &&
    `${product.name} ${product.farmerName}`.toLowerCase().includes(query.toLowerCase()));
  const add = (product: Product, quantity = 1) => setCart(items => {
    const found = items.find(item => item.product.id === product.id);
    return found
      ? items.map(item => item.product.id === product.id ? { ...item, quantity: Math.min(item.quantity + quantity, product.availableQty) } : item)
      : [...items, { product, quantity: Math.min(quantity, product.availableQty) }];
  });
  useEffect(() => { idempotencyKey.current = createIdempotencyKey(); }, [cart]);
  const total = cart.reduce((sum, item) => sum + Number(item.product.pricePerKg) * item.quantity, 0);

  const navItems: NavItem[] = identity?.role === 'ADMIN'
    ? [{ label: 'Dashboard', to: '/dashboard' }, { label: 'System Demonstration', to: '/system-demo' }, { label: 'My Account', to: '/account' }]
    : identity?.role === 'FARMER'
      ? [{ label: 'Dashboard', to: '/dashboard' }, { label: 'My Listings', to: '/farmer/listings' }, { label: 'Add Produce', to: '/farmer/add-produce' }, { label: 'Incoming Orders', to: '/farmer/orders' }, { label: 'My Account', to: '/account' }]
      : identity?.role === 'CONSUMER'
        ? [{ label: 'Dashboard', to: '/dashboard' }, { label: 'Marketplace', to: '/#market' }, { label: 'My Orders', to: '/orders' }, { label: 'My Account', to: '/account' }]
        : [{ label: 'Marketplace', to: '/#market' }, { label: 'How it works', to: '/#how' }];

  async function checkout() {
    if (identity?.role !== 'CONSUMER') { navigate('/login?next=/cart'); return; }
    if (!consumerId) { setNotice('Your consumer profile is not linked to this account. Contact support before checking out.'); return; }
    if (cart.length === 0) { setNotice('Add produce to your basket first.'); return; }
    setBusy(true);
    try {
      const response = await api.post('/orders', {
        consumerId: Number(consumerId), paymentMode: 'COD',
        items: cart.map(item => ({ productId: item.product.id, quantity: item.quantity })),
      }, { headers: { 'Idempotency-Key': idempotencyKey.current } });
      setCart([]);
      setNotice(`Order ${response.data.id} placed successfully.`);
      await api.get<Product[]>('/products').then(result => setProducts(result.data));
    } catch (error: any) {
      if (error.response && error.response.status < 500) idempotencyKey.current = createIdempotencyKey();
      setNotice(error.response?.data?.message || 'Order could not be placed. Stock may have changed; your basket is preserved.');
    } finally { setBusy(false); }
  }

  const protectedRedirect = (path: string) => identity ? '/dashboard' : `/login?next=${path}`;
  const navIsActive = (item: NavItem) => item.to === '/#market' || item.to === '/#how'
    ? location.pathname === '/' && (item.to === '/#market' ? location.hash !== '#how' : location.hash === '#how')
    : location.pathname === item.to || (item.to !== '/dashboard' && item.to !== '/account' && location.pathname.startsWith(`${item.to}/`));

  return <>
    <ToastViewport />
    <header className="topbar">
      <Link className="brand" to="/" aria-label="FarmDirect home">
        <span className="brand-mark"><Sprout size={23} /></span>farm<span>direct</span>
      </Link>
      <button className="mobile-menu-toggle" type="button" aria-label={mobileMenuOpen ? 'Close navigation menu' : 'Open navigation menu'} aria-expanded={mobileMenuOpen} onClick={() => setMobileMenuOpen(open => !open)}>
        {mobileMenuOpen ? <X size={21} /> : <Menu size={21} />}
      </button>
      <nav className={`primary-nav${mobileMenuOpen ? ' is-open' : ''}`} aria-label="Main navigation">
        {navItems.map(item => <Link key={item.to} className={navIsActive(item) ? 'active' : ''} aria-current={navIsActive(item) ? 'page' : undefined} to={item.to} onClick={() => setMobileMenuOpen(false)}>{item.label}</Link>)}
      </nav>
      <div className="topbar-actions">
        {identity ? <>
          <div className="user-chip"><span className="user-role">{identity.role}</span><span>{identity.sub}</span></div>
          <button className="signout" onClick={() => { localStorage.removeItem('farmdirect-token'); setMobileMenuOpen(false); navigate('/'); }}>Sign out</button>
        </> : <Link className="signin" to="/login">Sign in</Link>}
        <button className="basket" onClick={() => { setMobileMenuOpen(false); navigate('/cart'); }}><ShoppingBasket size={18} /><span>Basket</span><b>{cart.reduce((count, item) => count + item.quantity, 0)}</b></button>
      </div>
    </header>

    <Routes>
      <Route path="/login" element={<AuthPage mode="login" />} />
      <Route path="/register" element={<AuthPage mode="register" />} />
      <Route path="/account" element={identity ? <AccountPage /> : <Navigate to={protectedRedirect('/account')} replace />} />
      <Route path="/dashboard" element={identity ? <Dashboard /> : <Navigate to={protectedRedirect('/dashboard')} replace />} />
      <Route path="/system-demo" element={identity?.role === 'ADMIN' ? <SystemDemoPage /> : <Navigate to={protectedRedirect('/system-demo')} replace />} />
      <Route path="/orders" element={identity ? identity.role === 'CONSUMER' ? <Dashboard consumerView="orders" /> : identity.role === 'FARMER' ? <Dashboard farmerView="orders" /> : <Dashboard /> : <Navigate to={protectedRedirect('/orders')} replace />} />
      <Route path="/farmer/listings" element={identity?.role === 'FARMER' ? <Dashboard farmerView="listings" /> : <Navigate to={protectedRedirect('/farmer/listings')} replace />} />
      <Route path="/farmer/add-produce" element={identity?.role === 'FARMER' ? <Dashboard farmerView="add-produce" /> : <Navigate to={protectedRedirect('/farmer/add-produce')} replace />} />
      <Route path="/farmer/orders" element={identity?.role === 'FARMER' ? <Dashboard farmerView="orders" /> : <Navigate to={protectedRedirect('/farmer/orders')} replace />} />
      <Route path="/products/:id" element={<ProductDetail onAdd={add} />} />
      <Route path="/" element={<>
        <main>
          <section className="hero">
            <div className="hero-copy">
              <span className="eyebrow"><Leaf size={15} /> FROM LOCAL FARMS, WITH CARE</span>
              <h1>Good food.<br /><em>Closer to home.</em></h1>
              <p>Meet the farmers behind your food. Shop fresh, seasonal produce picked with care and delivered from nearby farms.</p>
              <div className="hero-actions"><a className="primary" href="#market">Shop the harvest <ArrowRight size={17} /></a><a className="text-link" href="#how">How it works</a></div>
              <div className="proof"><span>Freshly harvested</span><span>Local farmers</span><span>Fair prices</span></div>
            </div>
            <div className="hero-image" role="img" aria-label="Illustrated local farm landscape">
              <div className="image-label"><span className="dot" /> HARVESTED WITH CARE</div>
              <div className="image-caption">From their fields<br />to your table.</div>
              <span className="hero-stamp">GROWN<br />NEARBY</span>
            </div>
          </section>
          <section className="benefits" aria-label="FarmDirect benefits">
            <div><span className="benefit-icon"><Sprout /></span><p><b>Grown nearby</b><small>Meet the people who grow your food.</small></p></div>
            <div><span className="benefit-icon"><Leaf /></span><p><b>Fresh by season</b><small>Harvested at its best, never stored long.</small></p></div>
            <div><span className="benefit-icon"><Truck /></span><p><b>Fair for everyone</b><small>Better value for growers and you.</small></p></div>
          </section>
          <section className="market" id="market">
            <div className="section-head"><div><span className="eyebrow">THE GOOD STUFF, GROWN CLOSE</span><h2>Fresh from the farm</h2><p>Browse what’s in season and ready for your kitchen.</p></div><div className="search"><Search size={17} /><input aria-label="Search produce or farmer" placeholder="Search produce or farmer..." value={query} onChange={event => setQuery(event.target.value)} /></div></div>
            <div className="filters" aria-label="Product categories">{categories.map(value => <button className={category === value ? 'active' : ''} aria-pressed={category === value} key={value} onClick={() => setCategory(value)}>{value}</button>)}</div>
            {notice && <div className="notice" role="alert">{notice}<button aria-label="Dismiss notification" onClick={() => setNotice('')}>×</button></div>}
            {loadingProducts ? <div className="empty" role="status">Loading marketplace…</div> : visible.length === 0 ? <div className="empty" role="status">{query || category !== 'All' ? 'No products match those filters. Try another search or category.' : 'No available produce yet. Check back soon for the next harvest.'}</div> : <div className="products">{visible.map((product, index) => <article className="product" key={product.id}>
              <Link to={`/products/${product.id}`} className={`produce-art art-${index % 4}`} aria-label={`View ${product.name}`}><span>{product.category}</span><Leaf size={52} aria-hidden="true" /></Link>
              <div className="product-meta"><div><h3><Link to={`/products/${product.id}`}>{product.name}</Link></h3><span className="farmer"><Sprout size={13} />{product.farmerName || 'Local farmer'}</span></div><strong>₹{Number(product.pricePerKg).toFixed(2)}<small> / kg</small></strong></div>
              <div className="product-bottom"><span>{product.availableQty} kg available</span><button onClick={() => add(product)}>Add to basket <span aria-hidden="true">+</span></button></div>
            </article>)}</div>}
          </section>
          <section className="how" id="how"><div><span className="eyebrow">SIMPLE AS IT SHOULD BE</span><h2>Good food, a few clicks away.</h2></div><div className="steps"><article><b>01</b><h3>Browse the harvest</h3><p>See what’s fresh from farms near you.</p></article><article><b>02</b><h3>Choose your produce</h3><p>Pick what you need, at a fair price.</p></article><article><b>03</b><h3>Enjoy something good</h3><p>Your order supports the people who grow it.</p></article></div></section>
        </main>
        <footer><Link className="brand" to="/"><Sprout size={22} />farm<span>direct</span></Link><span>Good food should do good.</span><small>© 2026 FarmDirect · From local farms, with care.</small></footer>
      </>} />
      <Route path="/cart" element={<section className="cart-page"><span className="eyebrow">YOUR BASKET</span><h1>A little goodness.</h1>{cart.length === 0 ? <p>Your basket is waiting for something fresh. <Link to="/#market">Browse produce →</Link></p> : <><p>{consumerId ? 'Delivery uses your saved consumer profile.' : identity?.role === 'CONSUMER' ? 'Your consumer profile is not linked yet.' : 'Sign in as a consumer to check out.'}</p>{cart.map(item => <div className="cart-line" key={item.product.id}><span>{item.product.name} · ₹{item.product.pricePerKg}/kg</span><input aria-label={`Quantity for ${item.product.name}`} type="number" min="1" max={item.product.availableQty} value={item.quantity} onChange={event => setCart(items => items.map(value => value.product.id === item.product.id ? { ...value, quantity: Math.min(item.product.availableQty, Math.max(1, Number(event.target.value))) } : value))} /><button onClick={() => setCart(items => items.filter(value => value.product.id !== item.product.id))}>Remove</button></div>)}<h2>Total ₹{total.toFixed(2)}</h2><button className="primary" disabled={busy || !consumerId} onClick={checkout}>{busy ? 'Placing order…' : 'Place order · Cash on delivery'}</button>{notice && <p className="notice" role="alert">{notice}</p>}</>}</section>} />
      <Route path="*" element={<main className="dash not-found"><span className="eyebrow">PAGE NOT FOUND</span><h1>We couldn’t find that page.</h1><p>Use the navigation to continue browsing FarmDirect.</p><Link className="primary" to="/">Return to Marketplace</Link></main>} />
    </Routes>
  </>;
}

export default App;
