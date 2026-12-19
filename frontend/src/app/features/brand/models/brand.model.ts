export interface BrandResponse {
  id: number;

  name: string;

  description: string | null;

  active: boolean;

  createdAt: string;

  updatedAt: string;
}

export interface BrandRequest {
  name: string;

  description: string;
}

export interface BrandStatusRequest {
  active: boolean;
}
