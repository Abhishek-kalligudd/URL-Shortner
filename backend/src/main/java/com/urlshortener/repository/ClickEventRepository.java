package com.urlshortener.repository;

import com.urlshortener.entity.ClickEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.sql.Date;
import java.time.Instant;
import java.util.List;

public interface ClickEventRepository extends JpaRepository<ClickEvent, Long> {

    interface DailyClickProjection {
        Date getClickDate();
        long getClicks();
    }

    interface LabelCountProjection {
        String getLabel();
        long getClicks();
    }

    @Query(value = """
            SELECT DATE(clicked_at) AS clickDate, COUNT(*) AS clicks
            FROM click_events
            WHERE url_id = :urlId AND clicked_at >= :since
            GROUP BY DATE(clicked_at)
            ORDER BY clickDate ASC
            """, nativeQuery = true)
    List<DailyClickProjection> findDailyClicks(@Param("urlId") Long urlId, @Param("since") Instant since);

    @Query(value = """
            SELECT COALESCE(NULLIF(referrer, ''), 'Direct') AS label, COUNT(*) AS clicks
            FROM click_events
            WHERE url_id = :urlId
            GROUP BY COALESCE(NULLIF(referrer, ''), 'Direct')
            ORDER BY clicks DESC
            LIMIT 10
            """, nativeQuery = true)
    List<LabelCountProjection> findTopReferrers(@Param("urlId") Long urlId);

    @Query(value = """
            SELECT COALESCE(
                NULLIF(CONCAT_WS(' · ', NULLIF(browser, ''), NULLIF(os, ''), NULLIF(device_type, '')), ''),
                COALESCE(NULLIF(user_agent, ''), 'Unknown')
            ) AS label, COUNT(*) AS clicks
            FROM click_events
            WHERE url_id = :urlId
            GROUP BY label
            ORDER BY clicks DESC
            LIMIT 10
            """, nativeQuery = true)
    List<LabelCountProjection> findTopUserAgents(@Param("urlId") Long urlId);

    @Query(value = """
            SELECT COALESCE(
                NULLIF(CONCAT_WS(', ', NULLIF(city, ''), NULLIF(country, '')), ''),
                'Unknown'
            ) AS label, COUNT(*) AS clicks
            FROM click_events
            WHERE url_id = :urlId
            GROUP BY label
            ORDER BY clicks DESC
            LIMIT 10
            """, nativeQuery = true)
    List<LabelCountProjection> findTopLocations(@Param("urlId") Long urlId);
}
