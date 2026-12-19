package com.electromart.shop.repository;

import com.electromart.shop.entity.Shop;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class ShopRepositoryTest {

    @Autowired
    private ShopRepository shopRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void shouldSaveShopWithAuditDetails() {

        Shop shop = new Shop();

        shop.setShopCode(
                "TEST-" + UUID.randomUUID()
                        .toString().substring(0, 8)
        );

        shop.setShopName("Demo Electrical Shop");
        shop.setOwnerName("Demo Owner");
        shop.setCity("Varanasi");
        shop.setState("Uttar Pradesh");

        Shop savedShop = shopRepository.saveAndFlush(shop);

        Long shopId = savedShop.getId();

        assertNotNull(shopId);

        entityManager.clear();

        Shop fetchedShop = shopRepository.findById(shopId)
                .orElseThrow();

        assertNotNull(fetchedShop.getCreatedAt());
        assertNotNull(fetchedShop.getUpdatedAt());
        assertTrue(fetchedShop.isActive());

        assertEquals(
                "Demo Electrical Shop",
                fetchedShop.getShopName()
        );
    }
}