package com.avatcado;

import com.avatcado.core.Operation;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** VAT and GST validation. Submission operations queue work and return an acknowledgment. */
public final class VatService {
    private final AvatcadoClient client;

    VatService(AvatcadoClient client) { this.client = client; }

    /** Checks a VAT or GST number. Uses server defaults. */
    public Response<VatResult, VatMeta> validate(String number) {
        return AvatcadoClient.await(validateAsync(number));
    }

    /** Checks a VAT or GST number. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<VatResult, VatMeta>> validateAsync(String number) {
        return validateAsync(number, VatOptions.defaults());
    }

    /** Checks a VAT or GST number. */
    public Response<VatResult, VatMeta> validate(String number, VatOptions options) {
        return AvatcadoClient.await(validateAsync(number, options));
    }

    /** Checks a VAT or GST number. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<VatResult, VatMeta>> validateAsync(String number, VatOptions options) {
        return client.call(Operation.VALIDATE_VAT_NUMBER, options.arguments("vat_number", number), Decoder::vat);
    }

    /** Validates up to fifty entries, preserving order and mixed outcomes. Uses server defaults. */
    public Response<BatchResult, BatchMeta> validateBatch(List<String> numbers) {
        return AvatcadoClient.await(validateBatchAsync(numbers));
    }

    /** Validates up to fifty entries, preserving order and mixed outcomes. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<BatchResult, BatchMeta>> validateBatchAsync(List<String> numbers) {
        return validateBatchAsync(numbers, VatOptions.defaults());
    }

    /** Validates up to fifty entries, preserving order and mixed outcomes. */
    public Response<BatchResult, BatchMeta> validateBatch(List<String> numbers, VatOptions options) {
        return AvatcadoClient.await(validateBatchAsync(numbers, options));
    }

    /** Validates up to fifty entries, preserving order and mixed outcomes. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<BatchResult, BatchMeta>> validateBatchAsync(List<String> numbers, VatOptions options) {
        return client.call(Operation.BATCH_VALIDATE_VAT_NUMBERS, options.arguments("vat_numbers", List.copyOf(numbers)), Decoder::batch);
    }

    /** Submits a job requiring an enabled callback and a paid live key. Uses server defaults. */
    public Response<Submission, RequestInfo> submit(String number) {
        return AvatcadoClient.await(submitAsync(number));
    }

    /** Submits a job requiring an enabled callback and a paid live key. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<Submission, RequestInfo>> submitAsync(String number) {
        return submitAsync(number, VatOptions.defaults());
    }

    /** Submits a job requiring an enabled callback and a paid live key. */
    public Response<Submission, RequestInfo> submit(String number, VatOptions options) {
        return AvatcadoClient.await(submitAsync(number, options));
    }

    /** Submits a job requiring an enabled callback and a paid live key. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<Submission, RequestInfo>> submitAsync(String number, VatOptions options) {
        return client.call(Operation.ASYNC_VALIDATE_VAT_NUMBER, options.arguments("vat_number", number), Decoder::submission);
    }

    /** Submits a batch and returns inline rejections alongside the accepted count. Uses server defaults. */
    public Response<BatchSubmission, RequestInfo> submitBatch(List<String> numbers) {
        return AvatcadoClient.await(submitBatchAsync(numbers));
    }

    /** Submits a batch and returns inline rejections alongside the accepted count. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<BatchSubmission, RequestInfo>> submitBatchAsync(List<String> numbers) {
        return submitBatchAsync(numbers, VatOptions.defaults());
    }

    /** Submits a batch and returns inline rejections alongside the accepted count. */
    public Response<BatchSubmission, RequestInfo> submitBatch(List<String> numbers, VatOptions options) {
        return AvatcadoClient.await(submitBatchAsync(numbers, options));
    }

    /** Submits a batch and returns inline rejections alongside the accepted count. Cancel the returned future to abort the HTTP call. */
    public CompletableFuture<Response<BatchSubmission, RequestInfo>> submitBatchAsync(List<String> numbers, VatOptions options) {
        return client.call(Operation.ASYNC_BATCH_VALIDATE_VAT_NUMBERS, options.arguments("vat_numbers", List.copyOf(numbers)), Decoder::batchSubmission);
    }
}
