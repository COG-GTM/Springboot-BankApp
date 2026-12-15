package com.example.bankapp.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class InsightsPageController {

    @GetMapping("/insights")
    public String insights() {
        return "insights";
    }
}
