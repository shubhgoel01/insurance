package com.healthdekho.security;

import java.io.Serial;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.healthdekho.entity.Customer;
import com.healthdekho.repository.CustomerRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final CustomerRepository customerRepository;

    @Override
    public CustomerPrincipal loadUserByUsername(String email) {
        return customerRepository.findByEmail(email)
                .map(CustomerPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid email or password."));
    }

    public static final class CustomerPrincipal extends User {

        @Serial
        private static final long serialVersionUID = 1L;

        private final UUID customerId;
        private final boolean activeCustomer;

        private CustomerPrincipal(Customer customer) {
            super(customer.getEmail(), customer.getPasswordHash(), List.of());
            this.customerId = customer.getCustomerId();
            this.activeCustomer = "ACTIVE".equals(customer.getCustomerStatus());
        }

        public UUID getCustomerId() {
            return customerId;
        }

        public boolean isActiveCustomer() {
            return activeCustomer;
        }
    }
}
