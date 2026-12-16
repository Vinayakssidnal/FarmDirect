export type Product = {
  id: string;
  farmerId: number;
  name: string;
  description?: string;
  category: string;
  farmerName: string;
  pricePerKg: number;
  availableQty: number;
  harvestDate: string;
  expiryDate: string;
  status: string;
};
