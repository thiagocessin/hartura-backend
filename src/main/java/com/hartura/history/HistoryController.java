package com.hartura.history;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hartura.auth.User;

@RestController
@RequestMapping("/api/history")
public class HistoryController {

    private final HistoryService historyService;

    public HistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    @GetMapping
    public HistoryPage listar(@AuthenticationPrincipal User user,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int size) {
        return historyService.listar(user, cursor, size);
    }

    @GetMapping("/monthly-spend")
    public List<MonthlySpend> gastoMensal(@AuthenticationPrincipal User user) {
        return historyService.gastoMensal(user);
    }
}