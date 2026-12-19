package com.electromart.employee.mapper;

import com.electromart.employee.dto.EmployeeResponse;
import com.electromart.user.entity.AppUser;

import org.springframework.stereotype.Component;

@Component
public class EmployeeMapper {

    public EmployeeResponse toResponse(AppUser user) {

        return new EmployeeResponse(

                user.getId(),

                user.getFullName(),

                user.getEmail(),

                user.getPhone(),

                user.getRole(),

                user.isActive(),

                user.getCreatedAt(),

                user.getUpdatedAt()

        );

    }

}