package com.smartanime.controller;

import com.smartanime.common.R;
import com.smartanime.dto.HealthDTO;
import com.smartanime.dto.SystemConfigDTO;
import com.smartanime.service.SystemService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统接口，对应规格文档 4.8。
 */
@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
public class SystemController {

    private final SystemService systemService;

    @GetMapping("/health")
    public R<HealthDTO> health() {
        return R.ok(systemService.health());
    }

    @GetMapping("/config")
    public R<SystemConfigDTO> config() {
        return R.ok(systemService.config());
    }
}
