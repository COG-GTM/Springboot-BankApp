package com.example.bankapp.controller;

import com.example.bankapp.service.InsightsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.Map;

@RestController
@RequestMapping("/api/insights")
public class InsightsApiController {

    @Autowired
    private InsightsService insightsService;

    @GetMapping("/summary")
    public Map<String, Object> summary(Principal principal) {
        return insightsService.summaryFor(principal.getName());
    }
}
