package com.example.smartfrostapp.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.smartfrostapp.data.repository.ProductRepository
import com.example.smartfrostapp.utils.NotificationHelper

class ExpiryNotificationWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val products = ProductRepository.loadProducts()

        products.forEach { product ->
            when {
                product.expiryDays <= 0 -> {
                    NotificationHelper.sendExpiryWarning(
                        applicationContext,
                        product.name,
                        product.expiryDays
                    )
                }
                product.expiryDays <= 1 -> {
                    NotificationHelper.sendExpiryWarning(
                        applicationContext,
                        product.name,
                        product.expiryDays
                    )
                }
            }
        }

        return Result.success()
    }
}
