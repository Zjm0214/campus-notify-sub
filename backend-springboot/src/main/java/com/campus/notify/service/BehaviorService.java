package com.campus.notify.service;

import com.campus.notify.common.BusinessException;
import com.campus.notify.common.Constants;
import com.campus.notify.dto.BehaviorRequest;
import com.campus.notify.entity.Favorite;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.UserBehavior;
import com.campus.notify.repository.FavoriteRepository;
import com.campus.notify.repository.NoticeRepository;
import com.campus.notify.repository.UserBehaviorRepository;
import com.campus.notify.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/** 隐式画像: 点击、阅读时长、收藏、负反馈埋点 */
@Service
@RequiredArgsConstructor
public class BehaviorService {

    private static final Set<String> ALLOWED = Set.of(Constants.BehaviorType.CLICK, Constants.BehaviorType.READ,
            Constants.BehaviorType.FAVORITE, Constants.BehaviorType.DISLIKE);

    private final UserBehaviorRepository behaviorRepository;
    private final FavoriteRepository favoriteRepository;
    private final NoticeRepository noticeRepository;
    private final RecommendService recommendService;

    @Transactional
    public void record(BehaviorRequest req) {
        String type = req.getType().toUpperCase();
        if (!ALLOWED.contains(type)) {
            throw new BusinessException("不支持的行为类型: " + type);
        }
        Notice notice = noticeRepository.findById(req.getNoticeId())
                .orElseThrow(() -> new BusinessException(404, "公告不存在"));
        boolean favoriteRelated = Constants.BehaviorType.FAVORITE.equals(type)
                || Constants.BehaviorType.DISLIKE.equals(type);
        if (favoriteRelated && !Constants.NoticeStatus.APPROVED.equals(notice.getStatus())) {
            throw new BusinessException("公告未发布, 无法收藏或标记不感兴趣");
        }
        Long userId = SecurityUtils.userId();
        behaviorRepository.save(UserBehavior.builder()
                .userId(userId).noticeId(req.getNoticeId()).type(type)
                .durationSeconds(req.getDurationSeconds() == null ? 0 : req.getDurationSeconds())
                .build());

        if (Constants.BehaviorType.FAVORITE.equals(type)
                && !favoriteRepository.existsByUserIdAndNoticeId(userId, req.getNoticeId())) {
            favoriteRepository.save(Favorite.builder().userId(userId).noticeId(req.getNoticeId()).build());
        }
        if (Constants.BehaviorType.DISLIKE.equals(type)) {
            favoriteRepository.findByUserIdAndNoticeId(userId, req.getNoticeId())
                    .ifPresent(favoriteRepository::delete);
        }
        // 行为变化后让推荐矩阵缓存失效
        recommendService.invalidateMatrixCache();
    }

    public List<UserBehavior> myBehaviors() {
        return behaviorRepository.findByUserIdOrderByCreatedAtDesc(SecurityUtils.userId());
    }
}
