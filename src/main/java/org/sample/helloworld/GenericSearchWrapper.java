package org.sample.helloworld;

import org.opensearch.core.action.ActionListener;
import org.opensearch.action.search.SearchRequest;
import org.opensearch.action.search.SearchResponse;
import org.opensearch.client.node.NodeClient;
import org.opensearch.index.query.QueryBuilders;
import org.opensearch.search.builder.SearchSourceBuilder;
import java.util.List;

public class GenericSearchWrapper {

    private final NodeClient client;

    public GenericSearchWrapper(NodeClient client) {
        this.client = client;
    }

    /**
     * 通用异步搜索
     * @param indices 索引列表
     * @param queryJson 查询条件的 JSON 字符串 (例如: "{\"term\": {\"user\": \"kimchy\"}}")
     * @param size 返回条数 (可选)
     * @param from 偏移量 (可选)
     * @param callback 回调
     */
    public void searchAsync(List<String> indices, String queryJson, Integer size, Integer from, ResultCallback callback) {
        try {
            SearchRequest searchRequest = new SearchRequest();
            searchRequest.indices(indices.toArray(new String[0]));

            SearchSourceBuilder sourceBuilder = new SearchSourceBuilder();
            
            // 【核心】使用 wrapperQuery 解析 Clojure 传来的 JSON 字符串
            // 这样 Clojure 只需要负责写字符串，不需要接触 Java 对象
            sourceBuilder.query(QueryBuilders.wrapperQuery(queryJson));

            // 处理分页
            if (size != null) sourceBuilder.size(size);
            if (from != null) sourceBuilder.from(from);

            searchRequest.source(sourceBuilder);

            client.search(searchRequest, new ActionListener<SearchResponse>() {
                @Override
                public void onResponse(SearchResponse response) {
                    callback.onSuccess(response.toString());
                }

                @Override
                public void onFailure(Exception e) {
                    callback.onError(e);
                }
            });

        } catch (Exception e) {
            callback.onError(e);
        }
    }
}