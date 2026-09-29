package com.smartanime.controller;

import com.smartanime.common.PageResult;
import com.smartanime.common.R;
import com.smartanime.dto.DownloadRequest;
import com.smartanime.dto.DownloadSubmitDTO;
import com.smartanime.dto.ResourceDTO;
import com.smartanime.dto.SubgroupStatDTO;
import com.smartanime.service.DownloadService;
import com.smartanime.service.ResourceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 资源搜索接口，对应规格文档 4.3。
 */
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class ResourceController {

    private final ResourceService resourceService;
    private final DownloadService downloadService;

    @GetMapping("/search")
    public R<PageResult<ResourceDTO>> search(@RequestParam String keyword,
                                             @RequestParam(required = false) String resolution,
                                             @RequestParam(required = false) String language,
                                             @RequestParam(required = false) String subgroup,
                                             @RequestParam(required = false, defaultValue = "date") String sort,
                                             @RequestParam(defaultValue = "1") long page,
                                             @RequestParam(defaultValue = "20") long size) {
        return R.ok(resourceService.search(keyword, resolution, language, subgroup, sort, page, size));
    }

    @GetMapping("/subgroups")
    public R<List<SubgroupStatDTO>> subgroups(@RequestParam String keyword) {
        return R.ok(resourceService.subgroups(keyword));
    }

    /** 懒加载磁力链接：资源列表里不预抓，用户点「下载」时才回抓单集页并缓存 */
    @GetMapping("/{infoHash}/magnet")
    public R<Map<String, String>> magnet(@PathVariable String infoHash) {
        return R.ok(Map.of("infoHash", infoHash, "magnet", resourceService.magnet(infoHash)));
    }

    @PostMapping("/download")
    public R<DownloadSubmitDTO> download(@Valid @RequestBody DownloadRequest request) {
        return R.ok(downloadService.submit(request));
    }
}
