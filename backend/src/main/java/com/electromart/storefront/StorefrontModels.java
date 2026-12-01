package com.electromart.storefront;

import java.util.List;

/** Public DTOs deliberately omit wholesale, cost, exact stock and audit data. */
public final class StorefrontModels {
    private StorefrontModels() { }

    public record ImageInput(String assetPath, String altText) { }
    public record ListingInput(Long productId, String slug, String shortDescription,
                               String description, boolean featured, boolean published,
                               List<ImageInput> images) { }
    public record Image(String assetPath, String altText, int position) { }
    public record ManagementListing(String id, String productId, String slug, String shortDescription,
                                    String description, boolean featured, boolean published, String version,
                                    List<Image> images) { }
    public record Product(String id, String slug, String name, String categoryId, String category,
                          String brand, String shortDescription, String description, boolean featured,
                          String retailPrice, String currency, String taxBasis, String availability,
                          List<Image> images) { }
    public record Category(String id, String name, long productCount) { }
    public record Page<T>(List<T> items, int page, int size, long totalElements) { }
    public record Query(int page, int size, String search, Long categoryId) { }
}
