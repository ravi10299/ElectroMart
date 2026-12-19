package com.electromart.employee.service;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;
import com.electromart.common.exception.ResourceNotFoundException;

import com.electromart.common.response.PageResponse;

import com.electromart.employee.dto.*;
import com.electromart.employee.mapper.EmployeeMapper;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;
import com.electromart.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final UserRepository userRepository;

    private final EmployeeMapper employeeMapper;

    private final PasswordEncoder passwordEncoder;

    private final CurrentUserAccessService currentUserAccessService;


    // Get Employees With Pagination and Search

    @Transactional(readOnly = true)
    public PageResponse<EmployeeResponse> getEmployees(

            Jwt jwt,

            int page,

            int size,

            String search

    ) {

        AppUser admin = requireAdmin(jwt);

        if (page < 0 || size < 1 || size > 100) {

            throw new BadRequestException(
                    "Invalid pagination parameters"
            );

        }

        String keyword =
                search == null ? "" : search.trim();

        if (keyword.length() > 150) {

            throw new BadRequestException(
                    "Search text is too long"
            );

        }

        Pageable pageable = PageRequest.of(

                page,

                size,

                Sort.by(
                        Sort.Direction.DESC,
                        "id"
                )

        );

        Page<AppUser> employees =
                userRepository.searchEmployees(

                        admin.getShop().getId(),

                        keyword,

                        pageable

                );

        Page<EmployeeResponse> response =
                employees.map(employeeMapper::toResponse);

        return PageResponse.from(response);

    }


    // Create Employee

    @Transactional
    public EmployeeResponse createEmployee(

            Jwt jwt,

            EmployeeCreateRequest request

    ) {

        AppUser admin = requireAdmin(jwt);

        validateEmployeeRole(request.role());

        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmailIgnoreCase(email)) {

            throw new ConflictException(
                    "Email is already registered"
            );

        }

        AppUser employee = new AppUser();

        employee.setShop(admin.getShop());

        employee.setFullName(
                request.fullName().trim()
        );

        employee.setEmail(email);

        employee.setPhone(
                normalize(request.phone())
        );

        employee.setRole(request.role());

        employee.setPasswordHash(

                passwordEncoder.encode(
                        request.password()
                )

        );

        employee.setActive(true);

        try {

            AppUser savedEmployee =
                    userRepository.saveAndFlush(employee);

            return employeeMapper.toResponse(savedEmployee);

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Employee conflicts with existing data"
            );

        }

    }


    // Update Employee

    @Transactional
    public EmployeeResponse updateEmployee(

            Jwt jwt,

            Long employeeId,

            EmployeeUpdateRequest request

    ) {

        AppUser admin = requireAdmin(jwt);

        validateEmployeeRole(request.role());

        AppUser employee =
                findEditableEmployee(admin, employeeId);

        employee.setFullName(
                request.fullName().trim()
        );

        employee.setPhone(
                normalize(request.phone())
        );

        employee.setRole(request.role());

        AppUser updatedEmployee =
                userRepository.saveAndFlush(employee);

        return employeeMapper.toResponse(updatedEmployee);

    }


    // Activate or Deactivate Employee

    @Transactional
    public EmployeeResponse updateStatus(

            Jwt jwt,

            Long employeeId,

            EmployeeStatusRequest request

    ) {

        AppUser admin = requireAdmin(jwt);

        AppUser employee =
                findEditableEmployee(admin, employeeId);

        employee.setActive(request.active());

        AppUser updatedEmployee =
                userRepository.saveAndFlush(employee);

        return employeeMapper.toResponse(updatedEmployee);

    }


    // Reset Employee Password

    @Transactional
    public EmployeeResponse resetPassword(

            Jwt jwt,

            Long employeeId,

            EmployeePasswordRequest request

    ) {

        AppUser admin = requireAdmin(jwt);

        AppUser employee =
                findEditableEmployee(admin, employeeId);

        employee.setPasswordHash(

                passwordEncoder.encode(
                        request.password()
                )

        );

        AppUser updatedEmployee =
                userRepository.saveAndFlush(employee);

        return employeeMapper.toResponse(updatedEmployee);

    }


    // Verify Current User Is Shop Admin

    private AppUser requireAdmin(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (user.getRole() != Role.SHOP_ADMIN) {

            throw new AccessDeniedException(
                    "Only shop administrators can manage employees"
            );

        }

        return user;

    }


    // Find Employee Within Current Shop

    private AppUser findEditableEmployee(

            AppUser admin,

            Long employeeId

    ) {

        AppUser employee =
                userRepository.findByIdAndShop_Id(

                        employeeId,

                        admin.getShop().getId()

                ).orElseThrow(() ->

                        new ResourceNotFoundException(
                                "Employee not found"
                        )

                );

        if (employee.getRole() == Role.SHOP_ADMIN) {

            throw new AccessDeniedException(
                    "Shop administrator accounts cannot be modified here"
            );

        }

        return employee;

    }


    // Prevent Creation of Additional Admin Accounts

    private void validateEmployeeRole(Role role) {

        if (role == null) {

            throw new BadRequestException(
                    "Employee role is required"
            );

        }

        if (role == Role.SHOP_ADMIN) {

            throw new AccessDeniedException(
                    "Shop administrator role cannot be assigned"
            );

        }

    }


    // Normalize Optional String Fields

    private String normalize(String value) {

        if (value == null || value.isBlank()) {

            return null;

        }

        return value.trim();

    }

}