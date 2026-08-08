package com.mvs.messenger.util;

public interface ResultCallback<T> {
    void onResult(ApiResult<T> result);
}
