package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 一个待用户确认的动作，给界面画卡片用。
 *
 * <p>只带「用户需要看的东西」：动作名、后端查出来的说明、什么时候失效。
 * 参数**不带出去** —— 前端不需要它，带出去只会多一个可以被改的地方。</p>
 */
@Data
public class PendingConfirmDTO implements Serializable {

    private String id;

    /** 动作名，例如 deleteDownload */
    private String action;

    /** 后端查出来的说明，例如「删除下载任务《…》，并删除磁盘文件（约 18.4 GB）」 */
    private String summary;

    /** 失效时刻（毫秒时间戳） */
    private Long expiresAt;
}
