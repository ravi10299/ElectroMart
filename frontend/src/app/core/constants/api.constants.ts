export const API_BASE_URL =
  window.location.hostname === "localhost"
    ? "http://localhost:8080/api/v1"
    : "'https://electromart-backend-hp1m.onrender.com/api/v1'";

export const AUTH_API = {
  LOGIN: `${API_BASE_URL}/auth/login`,
  REGISTER: `${API_BASE_URL}/auth/register`,
  ME: `${API_BASE_URL}/auth/me`,
} as const;

export const SHOP_API = {
  ME: `${API_BASE_URL}/shops/me`,
} as const;

export const EMPLOYEE_API = {
  BASE: `${API_BASE_URL}/employees`,
} as const;

export const CATEGORY_API = {
  BASE: `${API_BASE_URL}/categories`,
} as const;

export const BRAND_API = {
  BASE: `${API_BASE_URL}/brands`,
} as const;

export const PRODUCT_API = {
  BASE: `${API_BASE_URL}/products`,
  OPTIONS: `${API_BASE_URL}/products/options`,
} as const;

export const SUPPLIER_API = {
  BASE: `${API_BASE_URL}/suppliers`,
} as const;

export const PURCHASE_API = {
  BASE: `${API_BASE_URL}/purchases`,
} as const;

export const INVENTORY_API = {
  BASE: `${API_BASE_URL}/inventory`,
  SUMMARY: `${API_BASE_URL}/inventory/summary`,
  ADJUSTMENTS: `${API_BASE_URL}/inventory/adjustments`,
} as const;

export const CUSTOMER_API = {
  BASE: `${API_BASE_URL}/customers`,
} as const;
