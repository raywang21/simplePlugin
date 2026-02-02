package org.sample.helloworld;

public interface ResultCallback {
    void onSuccess(String json);
    void onError(Exception e);
}