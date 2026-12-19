import { Role } from '../../auth/models/auth.model';

export type EmployeeRole = Exclude<Role, 'SHOP_ADMIN'>;

export interface EmployeeResponse {
  id: number;

  fullName: string;

  email: string;

  phone: string | null;

  role: Role;

  active: boolean;

  createdAt: string;

  updatedAt: string;
}

export interface EmployeeCreateRequest {
  fullName: string;

  email: string;

  phone: string;

  role: EmployeeRole;

  password: string;
}

export interface EmployeeUpdateRequest {
  fullName: string;

  phone: string;

  role: EmployeeRole;
}

export interface EmployeeStatusRequest {
  active: boolean;
}

export interface EmployeePasswordRequest {
  password: string;
}
