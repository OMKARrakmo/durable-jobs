package com.omkar.receiversample;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WebhookReceiptService {
    private final WebhookReceiptRepository receiptRepository;

    public WebhookReceiptService(WebhookReceiptRepository receiptRepository) {
        this.receiptRepository = receiptRepository;
    }

    @Transactional
    public boolean receiveOnce(UUID eventId) {

        int inserted = receiptRepository.insertReceipt(eventId);
        if( inserted==0 ) return false;

        int updatedRows = receiptRepository.incrementCounter();

        if (updatedRows !=1 ) throw new RuntimeException("update failed");
        return true;


    }
}
