import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Leaf, Sprout } from 'lucide-react';
import { api } from '../api';
import type { Product } from '../types';

type Farmer = {
  name: string;
  village: string;
  district: string;
  farmType: string;
  rating: number;
  ratingCount: number;
  verified: boolean;
};

export default function ProductDetail({ onAdd }: { onAdd: (product: Product, quantity: number) => void }) {
  const { id } = useParams();
  const [product, setProduct] = useState<Product | null>(null);
  const [farmer, setFarmer] = useState<Farmer | null>(null);
  const [quantity, setQuantity] = useState(1);
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    if (!id) return;
    api.get<Product>(`/products/${id}`)
      .then(async response => {
        if (!active) return;
        setProduct(response.data);
        try {
          const farmerResponse = await api.get<Farmer>(`/farmers/${response.data.farmerId}`);
          if (active) setFarmer(farmerResponse.data);
        } catch {
          if (active) setError('Product is available, but farmer details could not be loaded.');
        }
      })
      .catch(() => { if (active) setError('This product could not be found or loaded.'); });
    return () => { active = false; };
  }, [id]);

  if (!product) {
    return <main className="detail-page"><p>{error || 'Loading product…'}</p><Link to="/">Back to marketplace</Link></main>;
  }

  return <main className="detail-page">
    <Link className="text-link" to="/"><ArrowLeft size={15}/> Back to marketplace</Link>
    <article className="detail-card">
      <div className="detail-art"><span>{product.category}</span><Leaf size={72}/></div>
      <div className="detail-copy">
        <span className="eyebrow">FRESH FROM THE FARM</span>
        <h1>{product.name}</h1>
        <p className="detail-price">₹{Number(product.pricePerKg).toFixed(2)} <small>/ kg</small></p>
        {product.description && <p>{product.description}</p>}
        <p>{product.availableQty} kg currently available · Harvested {product.harvestDate}</p>
        <div className="farmer-detail">
          <Sprout size={18}/>
          <div><b>{farmer?.name || product.farmerName || 'Local farmer'}</b>
            <small>{farmer ? `${farmer.village || farmer.district} · ${farmer.farmType || 'Local farm'} · ${farmer.rating.toFixed(1)} / 5 (${farmer.ratingCount} ratings)` : 'Farmer profile details unavailable'}</small>
          </div>
        </div>
        {error && <p className="notice">{error}</p>}
        <label>Quantity in kg<input type="number" min="1" max={product.availableQty} value={quantity}
          onChange={event => setQuantity(Math.min(product.availableQty, Math.max(1, Number(event.target.value))))}/></label>
        <button className="primary" disabled={product.status !== 'AVAILABLE' || product.availableQty < 1}
          onClick={() => onAdd(product, quantity)}>Add to basket</button>
      </div>
    </article>
  </main>;
}
