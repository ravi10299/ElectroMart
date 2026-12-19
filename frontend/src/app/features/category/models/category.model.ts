export interface CategoryResponse {
  id: number;

  name: string;

  description: string | null;

  active: boolean;

  createdAt: string;

  updatedAt: string;
}

export interface CategoryRequest {
  name: string;

  description: string;
}

export interface CategoryStatusRequest {
  active: boolean;
}
