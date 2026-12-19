export interface ShopResponse {
  shopId: number;

  shopCode: string;

  shopName: string;

  ownerName: string | null;

  email: string | null;

  phone: string | null;

  gstin: string | null;

  address: string | null;

  city: string | null;

  state: string | null;

  pinCode: string | null;

  active: boolean;

  createdAt: string;

  updatedAt: string;
}

export interface ShopUpdateRequest {
  shopName: string;

  ownerName: string;

  email: string;

  phone: string;

  gstin: string;

  address: string;

  city: string;

  state: string;

  pinCode: string;
}
