package com.fooddelivery.config;

import com.fooddelivery.model.MenuItem;
import com.fooddelivery.model.Restaurant;
import com.fooddelivery.model.Role;
import com.fooddelivery.repository.RestaurantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** Inserts demo accounts, restaurants and menus the first time the application starts on an empty database. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {

    private final RestaurantRepository restaurantRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (restaurantRepository.count() > 0) {
            return;
        }

        Restaurant trattoria = restaurant("Mama's Trattoria", "Wood-fired pizza and fresh pasta", "Italian",
                "45 Cantonments Road", "Accra", "+233300000001", 35, 4L);
        item(trattoria, "Margherita Pizza", "Tomato, mozzarella, basil", "65.00", "Pizza", true);
        item(trattoria, "Spaghetti Carbonara", "Guanciale, egg yolk, pecorino", "72.00", "Pasta", true);
        item(trattoria, "Tiramisu", "Classic espresso dessert", "38.00", "Dessert", true);
        item(trattoria, "Truffle Risotto", "Seasonal special", "110.00", "Mains", false);

        Restaurant spice = restaurant("Spice Route", "North Indian curries and tandoor", "Indian",
                "3 Labone Crescent", "Accra", "+233300000002", 40, 4L);
        item(spice, "Butter Chicken", "Creamy tomato curry", "78.00", "Curry", true);
        item(spice, "Paneer Tikka", "Char-grilled cottage cheese", "60.00", "Starters", true);
        item(spice, "Garlic Naan", "Baked in the tandoor", "15.00", "Bread", true);

        Restaurant grill = restaurant("Kumasi Grill House", "Charcoal grills and local favourites", "Ghanaian",
                "21 Harper Road", "Kumasi", "+233300000003", 30, 5L);
        item(grill, "Jollof Rice with Grilled Chicken", "Smoky party jollof", "55.00", "Mains", true);
        item(grill, "Banku with Tilapia", "Served with hot pepper sauce", "70.00", "Mains", true);
        item(grill, "Kelewele", "Spiced fried plantain", "20.00", "Sides", true);

        restaurantRepository.save(trattoria);
        restaurantRepository.save(spice);
        restaurantRepository.save(grill);
        log.info("Seeded demo data:  {} restaurants",
                restaurantRepository.count());
    }



    private Restaurant restaurant(String name, String description, String cuisine, String address, String city,
                                  String phone, int minutes, Long ownerId) {
        return Restaurant.builder()
                .name(name)
                .description(description)
                .cuisineType(cuisine)
                .address(address)
                .city(city)
                .phone(phone)
                .estimatedDeliveryMinutes(minutes)
                .ownerId(ownerId)
                .build();
    }

    private void item(Restaurant restaurant, String name, String description, String price, String category,
                      boolean available) {
        restaurant.getMenuItems().add(MenuItem.builder()
                .name(name)
                .description(description)
                .price(new BigDecimal(price))
                .category(category)
                .available(available)
                .restaurant(restaurant)
                .build());
    }
}
