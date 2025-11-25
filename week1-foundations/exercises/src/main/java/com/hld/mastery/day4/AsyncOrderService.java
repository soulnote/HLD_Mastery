package com.hld.mastery.day4;

import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import java.util.concurrent.CompletableFuture;

@Service
public class AsyncOrderService {
    
    private final WebClient webClient;
    
    public AsyncOrderService(WebClient webClient) {
        this.webClient = webClient;
    }
    
    public CompletableFuture<OrderResponse> processOrderAsync(OrderRequest request) {
        
        // Parallel async calls
        CompletableFuture<PaymentResponse> paymentFuture = 
            webClient.post()
                .uri("/payment/validate")
                .bodyValue(request.getPayment())
                .retrieve()
                .bodyToMono(PaymentResponse.class)
                .toFuture();
        
        CompletableFuture<InventoryResponse> inventoryFuture = 
            webClient.post()
                .uri("/inventory/check")
                .bodyValue(request.getItems())
                .retrieve()
                .bodyToMono(InventoryResponse.class)
                .toFuture();
        
        // Combine results when both complete
        return paymentFuture.thenCombine(inventoryFuture, (payment, inventory) -> {
            if (!payment.isValid()) {
                throw new PaymentException("Invalid payment");
            }
            if (!inventory.isAvailable()) {
                throw new InventoryException("Items not available");
            }
            
            // Create order after validation
            return webClient.post()
                .uri("/orders/create")
                .bodyValue(request)
                .retrieve()
                .bodyToMono(Order.class)
                .map(order -> new OrderResponse(order.getId(), "SUCCESS"))
                .block();
        });
        
        // Total latency: max(200, 150) + 100 = 300ms (33% improvement)
    }
}