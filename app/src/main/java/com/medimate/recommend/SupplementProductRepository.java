package com.medimate.recommend;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.medimate.net.ApiClient;
import com.medimate.net.ApiException;
import com.medimate.recommend.model.SupplementProducts;
import com.medimate.recommend.model.SupplementProductsRequest;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 고민별 인기 영양제 제품 조회 (설계문서 8-11). 화면은 이 클래스만 부른다 */
public class SupplementProductRepository {

    public interface Callback {
        /** 메인 스레드. 실패하면 null */
        void onResult(SupplementProducts products);
    }

    private static final String TAG = "SupplementProducts";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    /**
     * @param concerns 고민 1~3개 (예: 위 건강)
     * @param avoid    드시는 성분·약·제품 이름. 비어 있지 않으면 원료 이름이 확인되고 겹치지 않는 제품만 온다
     */
    public void load(List<String> concerns, List<String> avoid, Callback callback) {
        executor.execute(() -> {
            SupplementProducts result = null;
            try {
                result = ApiClient.execute(ApiClient.get().supplementProducts(
                        new SupplementProductsRequest(concerns, avoid)));
            } catch (ApiException e) {
                // 고민·약 이름은 건강 정보라 남기지 않는다
                Log.w(TAG, "제품 조회 실패: HTTP " + e.httpStatus());
            } catch (RuntimeException e) {
                Log.w(TAG, "제품 조회 실패: " + e.getClass().getSimpleName());
            }
            SupplementProducts done = result;
            main.post(() -> callback.onResult(done));
        });
    }
}
