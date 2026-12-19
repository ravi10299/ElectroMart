export type Role = 'SHOP_ADMIN' | 'MANAGER' | 'CASHIER' | 'STAFF' | 'ACCOUNTANT';

export interface LoginRequest {
  email: string;
  password: string;
}

export interface CurrentUserResponse {
  userId: number;
  fullName: string;
  email: string;
  role: Role;
  shopId: number;
  shopCode: string;
  shopName: string;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: CurrentUserResponse;
}

export interface RegisterRequest {
  shopCode: string;
  shopName: string;
  fullName: string;
  email: string;
  password: string;
  phone: string;
  city: string;
  state: string;
}

export interface RegisterResponse {
  shopId: number;
  shopCode: string;
  shopName: string;
  userId: number;
  fullName: string;
  email: string;
  role: Role;
}
