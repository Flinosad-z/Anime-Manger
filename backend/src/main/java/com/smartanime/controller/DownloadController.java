package com.smartanime.controller;

import com.smartanime.common.R;
import com.smartanime.dto.ClassifyRequest;
import com.smartanime.dto.DownloadTaskDTO;
import com.smartanime.dto.ImportResultDTO;
import com.smartanime.service.DownloadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 下载管理接口，对应规格文档 4.4。
 */
@RestController
@RequestMapping("/api/downloads")
@RequiredArgsConstructor
public class DownloadController {

    private final DownloadService downloadService;

    @GetMapping
    public R<List<DownloadTaskDTO>> list() {
        return R.ok(downloadService.list());
    }

    @GetMapping("/{hash}")
    public R<DownloadTaskDTO> detail(@PathVariable String hash) {
        return R.ok(downloadService.detail(hash));
    }

    @PostMapping("/{hash}/sync")
    public R<ImportResultDTO> sync(@PathVariable String hash) {
        return R.ok(downloadService.sync(hash));
    }

    /**
     * 把一个「下完了但没归属」的任务归到某部番剧下，并立刻尝试入库。
     *
     * <p>对应提交弹窗里那句「暂不关联（稍后在下载页处理）」——
     * 在此之前下载页并没有任何接口能完成这件事。</p>
     */
    @PostMapping("/{hash}/classify")
    public R<ImportResultDTO> classify(@PathVariable String hash,
                                       @Valid @RequestBody ClassifyRequest request) {
        return R.ok(downloadService.classify(hash, request.getAnimeId()));
    }

    /**
     * 删除任务。deleteFiles 默认 false —— 误删种子只是重新下载，
     * 误删已经下好的 40GB 视频文件却是不可逆的，所以默认值取更安全的那个。
     */
    @DeleteMapping("/{hash}")
    public R<Void> delete(@PathVariable String hash,
                          @RequestParam(defaultValue = "false") boolean deleteFiles) {
        downloadService.delete(hash, deleteFiles);
        return R.ok();
    }

    /**
     * 只清掉本地记录，完全不碰 qBittorrent。
     *
     * <p>给「qBittorrent 已经不可用」时留的出口。上面那个删除接口现在会回查确认，
     * 确认不了就如实报失败并保留记录 —— 那样才诚实，但代价是 qBittorrent 长期不可用时
     * 这些记录会永远留在下载页上，所以得有一条明确的路可以把它们清掉。</p>
     *
     * <p>与删除分开成一个端点而不是加个参数：这两件事的后果完全不同，
     * 混在一个接口里，前端很容易在「删除失败」时顺手退化成调它，用户根本不会察觉
     * 自己其实跳过了 qBittorrent。</p>
     */
    @PostMapping("/{hash}/forget")
    public R<Void> forget(@PathVariable String hash) {
        downloadService.forget(hash);
        return R.ok();
    }
}
