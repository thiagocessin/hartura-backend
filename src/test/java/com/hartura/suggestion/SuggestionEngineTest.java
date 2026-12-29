package com.hartura.suggestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.hartura.auth.User;
import com.hartura.pantry.PantryItem;
import com.hartura.pantry.PantryRepository;
import com.hartura.pantry.PantryStatus;
import com.hartura.purchase.Purchase;
import com.hartura.purchase.Purchase.PurchasedItem;
import com.hartura.purchase.PurchaseRepository;

class SuggestionEngineTest {

    @Mock
    private PantryRepository pantryRepository;

    @Mock
    private PurchaseRepository purchaseRepository;
}
