import { FormEvent, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, getTokenClaims } from '../api';
import type { Product } from '../types';

type Order={id:number;consumerId:number;status:string;totalAmount:number;deliveryAddress:string;items:{productName:string;quantity:number;lineTotal:number}[];rated:boolean;ratingReview?:string|null};
type Farmer={id:number;name:string;phone:string;village:string;district:string;farmType:string;verified:boolean;active:boolean;rating:number;ratingCount:number};
type Consumer={id:number;name:string;email:string;phone:string;address:string;city:string};
type ConsumerView = 'dashboard' | 'orders';
type FarmerView = 'dashboard' | 'listings' | 'add-produce' | 'orders';
export default function Dashboard({consumerView='dashboard',farmerView='dashboard'}:{consumerView?:ConsumerView;farmerView?:FarmerView}={}){
 const identity=getTokenClaims(); const role=identity?.role; const id=identity?.profileId;
 const [notice,setNotice]=useState('');const [farmer,setFarmer]=useState<Farmer|null>(null);const [farmers,setFarmers]=useState<Farmer[]>([]);
 const [products,setProducts]=useState<Product[]>([]);const [orders,setOrders]=useState<Order[]>([]);
 const [consumer,setConsumer]=useState<Consumer|null>(null);const [consumers,setConsumers]=useState<Consumer[]>([]);const [busy,setBusy]=useState(false);
 const [editingProduct,setEditingProduct]=useState<Product|null>(null);const [stockInputs,setStockInputs]=useState<Record<string,string>>({});
 async function load(){
  try{
   if(role==='FARMER'&&id){
    const [f,p,o]=await Promise.all([api.get<Farmer>(`/farmers/${id}`),api.get<Product[]>(`/products?farmerId=${id}`),api.get<Order[]>(`/orders/farmer/${id}`)]);
    setFarmer(f.data);setProducts(p.data);setOrders(o.data);
   }else if(role==='CONSUMER'&&id){
    if(consumerView==='orders'){
     const o=await api.get<Order[]>(`/orders?consumerId=${id}`);setOrders(o.data);
    }else{
     const [c,o]=await Promise.all([api.get<Consumer>(`/consumers/${id}`),api.get<Order[]>(`/orders?consumerId=${id}`)]);
     setConsumer(c.data);setOrders(o.data);
    }
   }else if(role==='ADMIN'){
    const [farmerResponse,consumerResponse,productResponse,orderResponse]=await Promise.all([
     api.get<Farmer[]>('/farmers'),api.get<Consumer[]>('/consumers'),api.get<Product[]>('/products'),api.get<Order[]>('/orders/admin'),
    ]);
    setFarmers(farmerResponse.data);setConsumers(consumerResponse.data);setProducts(productResponse.data);setOrders(orderResponse.data);
   }
  }catch(e:any){setNotice(e.response?.data?.message||'Could not load dashboard data.');}
 }
 useEffect(()=>{if(identity)load();},[role,id,consumerView,farmerView]);
 async function saveProduct(e:FormEvent<HTMLFormElement>){
  e.preventDefault();setBusy(true);const form=e.currentTarget;const data=new FormData(form);
  const listing={name:String(data.get('name')),description:String(data.get('description')),category:String(data.get('category')),pricePerKg:Number(data.get('price')),harvestDate:String(data.get('harvestDate')),shelfLifeDays:Number(data.get('shelfLifeDays')||5)};
  try{
   if(editingProduct){await api.put(`/products/${editingProduct.id}`,listing);setNotice('Listing updated.');}
   else{await api.post('/products',{...listing,farmerId:id,quantity:Number(data.get('quantity'))});setNotice('Your listing is live.');}
   setEditingProduct(null);form.reset();await load();
  }catch(err:any){setNotice(err.response?.data?.message||'Could not save this listing.');}
  finally{setBusy(false);}
 }
 async function archiveProduct(product:Product){
  if(!window.confirm(`Remove ${product.name} from the marketplace?`))return;
  try{await api.delete(`/products/${product.id}`);setNotice('Listing removed from the marketplace.');await load();}
  catch(e:any){setNotice(e.response?.data?.message||'Could not remove listing.');}
 }
 async function addStock(product:Product){
  const quantity=Number(stockInputs[product.id]);
  if(!(quantity>0)){setNotice('Enter a positive amount of stock to add.');return;}
  try{await api.patch(`/products/${product.id}/stock`,{quantity});setStockInputs(values=>({...values,[product.id]:''}));setNotice('Stock updated.');await load();}
  catch(e:any){setNotice(e.response?.data?.message||'Could not update stock.');}
 }
 async function orderAction(orderId:number,action:string,value?:string,review?:string){
  try{
   const params=new URLSearchParams();
   if(value)params.set('value',value);
   if(action==='rate'&&review?.trim())params.set('review',review.trim());
   const query=params.size?`?${params.toString()}`:'';
   await api.put(`/orders/${orderId}/${action}${query}`);
   setNotice(action==='rate'?'Thanks for rating your farmer.':'Order updated.');await load();
  }catch(e:any){setNotice(e.response?.data?.message||'That order action could not be completed.');}
 }
 async function verify(farmerId:number){try{await api.put(`/farmers/${farmerId}/verify`);setNotice(`Farmer ${farmerId} verified.`);await load();}catch(e:any){setNotice(e.response?.data?.message||'Could not verify farmer.');}}
 if(!identity)return <main className="dash"><h1>Sign in to see your dashboard</h1><Link className="primary" to="/login">Sign in</Link></main>;
 return <main className="dash"><span className="eyebrow">YOUR FARMDIRECT SPACE</span><h1>{role==='FARMER'?(farmerView==='listings'?'My Listings':farmerView==='add-produce'?'Add Produce':farmerView==='orders'?'Incoming Orders':'Farmer Dashboard'):role==='CONSUMER'?(consumerView==='orders'?'My Orders':'Consumer Dashboard'):'Administrator Dashboard'}</h1>{notice&&<div className="notice">{notice}<button onClick={()=>setNotice('')}>×</button></div>}
 {role==='FARMER'&&farmerView==='dashboard'&&<>
 <div className="dash-stats"><div><small>VERIFICATION</small><b>{farmer?.verified?'Verified':'Pending review'}</b></div><div><small>ACTIVE LISTINGS</small><b>{products.filter(p=>p.status==='AVAILABLE').length}</b></div><div><small>ORDERS RECEIVED</small><b>{orders.length}</b></div><div><small>FARM RATING</small><b>{farmer?.rating?.toFixed(1)||'?'} ({farmer?.ratingCount||0})</b></div></div>
 <section className="dash-panel overview-panel"><div className="panel-heading"><div><span className="eyebrow">YOUR FARM</span><h2>{farmer?.name||'Farm profile'}</h2></div><Link className="mini-action" to="/account">Edit account</Link></div><p>{farmer?`${farmer.village}, ${farmer.district} ? ${farmer.farmType}`:'Loading farm profile?'}</p><p className="status-line">Verification: <strong className={farmer?.verified?'status-good':'status-pending'}>{farmer?.verified?'Verified':'Pending review'}</strong></p></section>
 <section className="dash-panel"><div className="panel-heading"><h2>Recent listings</h2><Link to="/farmer/listings">View all listings ?</Link></div>{products.length?products.slice(0,3).map(p=><div className="dash-row" key={p.id}><b>{p.name}</b><span>{p.category}</span><span>{p.availableQty} kg ? {p.status}</span></div>):<p>No listings yet. <Link to="/farmer/add-produce">Add your first produce listing.</Link></p>}</section>
 <section className="dash-panel"><div className="panel-heading"><h2>Recent incoming orders</h2><Link to="/farmer/orders">View all orders ?</Link></div><OrderList orders={orders.slice(0,3)} role={role} action={orderAction}/></section>
 </>}
 {role==='FARMER'&&farmerView==='listings'&&<section className="dash-panel"><div className="panel-heading"><h2>Produce listings</h2><Link className="primary" to="/farmer/add-produce">Add produce</Link></div>{editingProduct&&<form className="product-form" onSubmit={saveProduct} key={editingProduct.id}><label>Produce name<input required name="name" defaultValue={editingProduct.name}/></label><label>Description<textarea name="description" defaultValue={editingProduct.description||''}/></label><label>Category<input required name="category" defaultValue={editingProduct.category}/></label><label>Price / kg<input required type="number" name="price" min="0.01" step="0.01" defaultValue={editingProduct.pricePerKg}/></label><label>Harvest date<input required type="date" name="harvestDate" defaultValue={editingProduct.harvestDate}/></label><label>Shelf life days<input type="number" name="shelfLifeDays" min="1" defaultValue="5"/></label><button className="primary" disabled={busy}>Save changes</button><button className="mini-action" type="button" onClick={()=>setEditingProduct(null)}>Cancel</button></form>}{products.length?products.map(p=><div className="dash-row product-row" key={p.id}><b>{p.name}</b><span>{p.category} ? ?{p.pricePerKg}/kg</span><span>{p.availableQty} kg ? {p.status}</span><div className="product-actions"><button className="mini-action" onClick={()=>setEditingProduct(p)}>Edit</button><label>Add stock<input aria-label={`Stock to add for ${p.name}`} type="number" min="0.01" step="0.01" value={stockInputs[p.id]||''} onChange={event=>setStockInputs(values=>({...values,[p.id]:event.target.value}))}/></label><button className="mini-action" onClick={()=>addStock(p)}>Add stock</button><button className="mini-action danger-action" onClick={()=>archiveProduct(p)}>Remove listing</button></div></div>):<p>No produce listings yet. Add your first listing when your account is verified.</p>}</section>}
 {role==='FARMER'&&farmerView==='add-produce'&&<section className="dash-panel"><span className="eyebrow">LIST A HARVEST</span><h2>Add produce</h2><p>New listings are available to verified farmers.</p><form className="product-form" key={editingProduct?.id||'new-product'} onSubmit={saveProduct}><label>Produce name<input required name="name" defaultValue={editingProduct?.name||''}/></label><label>Description<textarea name="description" defaultValue={editingProduct?.description||''}/></label><label>Category<input required name="category" placeholder="Vegetables" defaultValue={editingProduct?.category||''}/></label><label>Price / kg<input required type="number" name="price" min="0.01" step="0.01" defaultValue={editingProduct?.pricePerKg||''}/></label><label>Available quantity (kg)<input required type="number" name="quantity" min="0.01" step="0.01"/></label><label>Harvest date<input required type="date" name="harvestDate" defaultValue={editingProduct?.harvestDate||''}/></label><label>Shelf life (days)<input type="number" name="shelfLifeDays" min="1" defaultValue="5"/></label><button className="primary" disabled={busy}>Add produce</button></form></section>}
 {role==='FARMER'&&farmerView==='orders'&&<section className="dash-panel"><span className="eyebrow">FULFILMENT</span><h2>Incoming orders</h2><OrderList orders={orders} role={role} action={orderAction}/></section>}

 {role==='CONSUMER'&&consumerView==='dashboard'&&<>
 <div className="dash-stats"><div><small>ORDERS</small><b>{orders.length}</b></div><div><small>ACTIVE ORDERS</small><b>{orders.filter(o=>!['DELIVERED','CANCELLED'].includes(o.status)).length}</b></div><div><small>LAST ORDER</small><b>{orders[0]?`#${orders[0].id}`:'?'}</b></div></div>
 <section className="dash-panel"><div className="panel-heading"><div><span className="eyebrow">YOUR ACCOUNT</span><h2>{consumer?.name||'Your profile'}</h2></div><Link className="mini-action" to="/account">Manage account</Link></div><p>{consumer?`${consumer.address}, ${consumer.city}`:'Loading your saved delivery details?'}</p><Link className="primary" to="/#market">Browse Marketplace</Link></section>
 <section className="dash-panel"><div className="panel-heading"><h2>Recent orders</h2><Link to="/orders">View order history ?</Link></div><OrderList orders={orders.slice(0,3)} role={role} action={orderAction}/></section>
 </>}
 {role==='CONSUMER'&&consumerView==='orders'&&<section className="dash-panel"><span className="eyebrow">PURCHASE HISTORY</span><h2>Order history</h2><OrderList orders={orders} role={role} action={orderAction}/></section>}

 {role==='ADMIN'&&<>
 <div className="dash-stats"><div><small>FARMERS</small><b>{farmers.length}</b></div><div><small>PENDING VERIFICATION</small><b>{farmers.filter(f=>!f.verified).length}</b></div><div><small>CONSUMERS</small><b>{consumers.length}</b></div><div><small>PRODUCTS / ORDERS</small><b>{products.length} / {orders.length}</b></div></div>
 <section className="dash-panel"><h2>Pending farmers</h2>{farmers.filter(f=>!f.verified).length?farmers.filter(f=>!f.verified).map(f=><div className="dash-row" key={f.id}><b>{f.name}</b><span>{f.district} · Needs verification</span><button className="mini-action" onClick={()=>verify(f.id)}>Verify farmer</button></div>):<p>No farmers are waiting for verification.</p>}</section>
 <section className="dash-panel"><h2>Verified farmers</h2>{farmers.filter(f=>f.verified).length?farmers.filter(f=>f.verified).map(f=><div className="dash-row" key={f.id}><b>{f.name}</b><span>{f.district} · Verified</span></div>):<p>No verified farmers yet.</p>}</section>
 <section className="dash-panel"><h2>Consumers</h2>{consumers.length?consumers.map(c=><div className="dash-row" key={c.id}><b>{c.name}</b><span>{c.email}</span><span>{c.city}</span></div>):<p>No consumer profiles yet.</p>}</section>
 <section className="dash-panel"><h2>Products</h2>{products.length?products.map(p=><div className="dash-row" key={p.id}><b>{p.name}</b><span>{p.farmerName} · {p.category}</span><span>₹{p.pricePerKg}/kg · {p.availableQty} kg · {p.status}</span></div>):<p>No products are listed yet.</p>}</section>
 <section className="dash-panel"><h2>Orders</h2>{orders.length?orders.map(o=><div className="dash-row" key={o.id}><b>Order #{o.id}</b><span>Consumer #{o.consumerId} · {o.status}</span><span>₹{Number(o.totalAmount).toFixed(2)}</span></div>):<p>No orders have been placed yet.</p>}</section>
 </>}
 </main>
}
function OrderList({orders,role,action}:{orders:Order[];role:string;action:(id:number,action:string,value?:string,review?:string)=>void}){
 const [ratings,setRatings]=useState<Record<number,string>>({});
 const [reviews,setReviews]=useState<Record<number,string>>({});
 return orders.length?<div>{orders.map(o=><article className="order-card" key={o.id}>
  <div className="order-heading"><b>Order #{o.id}</b><span className={`status status-${o.status.toLowerCase()}`}>{o.status}</span></div>
  <p>{o.items?.map(i=>`${i.productName} × ${i.quantity} kg`).join(' · ')}</p><small>Delivery: {o.deliveryAddress}</small>
  {o.ratingReview&&<p className="saved-review">Your review: “{o.ratingReview}”</p>}
  <div className="order-foot"><b>₹{Number(o.totalAmount).toFixed(2)}</b>
   {role==='CONSUMER'&&['PLACED','CONFIRMED'].includes(o.status)&&<button className="mini-action danger-action" onClick={()=>action(o.id,'cancel')}>Cancel order</button>}
   {role==='FARMER'&&['PLACED','CONFIRMED','SHIPPED'].includes(o.status)&&<button className="mini-action" onClick={()=>action(o.id,'status',o.status==='PLACED'?'CONFIRMED':o.status==='CONFIRMED'?'SHIPPED':'DELIVERED')}>Update order</button>}
  </div>
  {role==='CONSUMER'&&o.status==='DELIVERED'&&!o.rated&&<div className="review-form">
   <label>Rating<select value={ratings[o.id]||'5'} onChange={event=>setRatings(values=>({...values,[o.id]:event.target.value}))}>
    {[5,4,3,2,1].map(value=><option key={value} value={value}>{value} / 5</option>)}</select></label>
   <label>Review<textarea maxLength={1000} value={reviews[o.id]||''} onChange={event=>setReviews(values=>({...values,[o.id]:event.target.value}))} placeholder="Share your experience (optional)"/></label>
   <button className="mini-action" onClick={()=>action(o.id,'rate',ratings[o.id]||'5',reviews[o.id]||'')}>Submit rating</button>
  </div>}
 </article>)}</div>:<div className="empty">No orders yet. <Link to="/#market">Browse fresh produce →</Link></div>
}
