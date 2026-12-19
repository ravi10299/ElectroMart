package com.electromart.product.dto;

import com.electromart.product.enums.ProductUnit;

import java.util.List;

public record ProductOptionsResponse(

        List<Option> categories,

        List<Option> brands,

        List<ProductUnit> units

) {

    public record Option(

            Long id,

            String name,

            boolean active

    ) {
    }

}