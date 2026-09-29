package com.smartanime.controller;

import com.smartanime.common.R;
import com.smartanime.dto.SubscriptionDTO;
import com.smartanime.dto.SubscriptionSaveRequest;
import com.smartanime.service.SubscriptionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 订阅追番接口，对应规格文档 4.6。
 */
@RestController
@RequestMapping("/api/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    @GetMapping
    public R<List<SubscriptionDTO>> list() {
        return R.ok(subscriptionService.list());
    }

    @PostMapping
    public R<SubscriptionDTO> create(@Valid @RequestBody SubscriptionSaveRequest request) {
        return R.ok(subscriptionService.create(request));
    }

    @PutMapping("/{id}")
    public R<SubscriptionDTO> update(@PathVariable Long id,
                                     @Valid @RequestBody SubscriptionSaveRequest request) {
        return R.ok(subscriptionService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        subscriptionService.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/check")
    public R<Map<String, Object>> check(@PathVariable Long id) {
        return R.ok(subscriptionService.check(id));
    }
}
