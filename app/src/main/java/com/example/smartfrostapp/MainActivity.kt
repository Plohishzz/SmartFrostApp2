package com.example.smartfrostapp

import android.Manifest
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout

import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.widget.addTextChangedListener
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.smartfrostapp.data.model.ActionHistoryEntry
import com.example.smartfrostapp.data.model.ActionType
import com.example.smartfrostapp.data.model.BarcodeProduct
import com.example.smartfrostapp.data.model.Product
import com.example.smartfrostapp.data.model.ProductTemplate
import com.example.smartfrostapp.data.repository.ActionHistoryRepository
import com.example.smartfrostapp.data.repository.BarcodeRepository
import com.example.smartfrostapp.data.repository.PendingSyncRepository
import com.example.smartfrostapp.data.repository.ProductRepository
import com.example.smartfrostapp.data.repository.ProductTemplates
import com.example.smartfrostapp.data.repository.UserProductTemplates
import com.example.smartfrostapp.databinding.ActivityMainBinding
import com.example.smartfrostapp.databinding.DialogAddCategoryBinding
import com.example.smartfrostapp.databinding.DialogAddProductNewBinding
import com.example.smartfrostapp.databinding.DialogCategoryPickerBinding
import com.example.smartfrostapp.databinding.DialogIconPickerBinding
import com.example.smartfrostapp.databinding.DialogQuantitySelectorBinding
import com.example.smartfrostapp.databinding.ScreenLoginBinding
import com.example.smartfrostapp.databinding.ScreenProductsBinding
import com.example.smartfrostapp.databinding.ScreenHistoryBinding
import com.example.smartfrostapp.databinding.ScreenScannerBinding
import com.example.smartfrostapp.databinding.ScreenSettingsBinding
import com.example.smartfrostapp.databinding.ScreenRegisterBinding
import com.example.smartfrostapp.databinding.ScreenProfileBinding
import com.example.smartfrostapp.ui.history.HistoryAdapter
import com.example.smartfrostapp.ui.adapters.SuggestionAdapter
import com.example.smartfrostapp.ui.dialogs.IconAdapter
import com.example.smartfrostapp.ui.products.ProductAdapter
import com.example.smartfrostapp.databinding.ScreenRecipesBinding
import com.example.smartfrostapp.databinding.ScreenRecipeDetailBinding
import com.example.smartfrostapp.databinding.ScreenStatisticsBinding
import com.example.smartfrostapp.ui.recipes.RecipeAdapter
import com.example.smartfrostapp.network.ApiClient
import com.example.smartfrostapp.ui.products.ProductListItem
import com.example.smartfrostapp.utils.Constants
import com.example.smartfrostapp.utils.NotificationHelper
import com.example.smartfrostapp.utils.calculateDaysRemaining
import com.example.smartfrostapp.workers.NotificationScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import com.example.smartfrostapp.utils.NetworkConstants

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: SharedPreferences

    // Данные сессии
    private var isLoggedIn = false
    private var userId: Int = 0
    private var userToken: String = ""

    private var currentProductsBinding: ScreenProductsBinding? = null
    private var recipesBindingRef: ScreenRecipesBinding? = null
    private val products = mutableListOf<Product>()
    private val categories = mutableListOf("Молочное", "Мясо", "Рыба", "Овощи", "Фрукты", "Бакалея", "Напитки", "Замороженное", "Соусы и приправы", "Прочее")
    private val units = listOf("кг", "л", "шт", "г", "уп")

    private var searchQuery: String = ""
    private var selectedSort: String = "default"
    private var sortAscending: Boolean = true
    private val selectedCategoryFilters = mutableSetOf<String>()

    private var allRecipes: List<ApiClient.RecipeResponse> = emptyList()
    private var recipeFilterMode: String = "all"

    private lateinit var cameraExecutor: ExecutorService
    private var barcodeScanner: BarcodeScanner? = null
    private var isScanningActive = false
    private var lastScanTime: Long = 0
    private val SCAN_INTERVAL_MS = 300L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

        // ВОССТАНАВЛИВАЕМ СЕССИЮ ПРИ ЗАПУСКЕ И ПЕРЕВОРОТЕ ЭКРАНА!
        isLoggedIn = prefs.getBoolean("is_logged_in", false)
        userId = prefs.getInt("user_id", 0)
        userToken = prefs.getString("user_token", "") ?: ""

        /*isLoggedIn = true
        userId = 1
        userToken = "" */ /* тест логина без входа*/

        UserProductTemplates.init(this)
        ProductRepository.init(this, userId)
        ActionHistoryRepository.init(this, userId)
        BarcodeRepository.init(this)
        PendingSyncRepository.init(this, userId)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cameraExecutor = Executors.newSingleThreadExecutor()

        // СНАЧАЛА настраиваем слушатель нажатий нижнего меню
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_overview -> {
                    showProducts()
                    true
                }
                R.id.nav_recipes -> {
                    showRecipes()
                    true
                }
                R.id.nav_profile -> {
                    showHistoryFromNav()
                    true
                }
                R.id.nav_settings -> {
                    showSettings()
                    true
                }
                else -> true
            }
        }

        binding.fabScanner.setOnClickListener {
            showScanner()
        }

        // ПОТОМ решаем, что рисовать
        if (intent.getBooleanExtra("go_to_login", false)) {
            showLogin()
        } else if (!isLoggedIn) {
            showLogin()
        } else {
            // Достаем сохраненную вкладку (если экран перевернули) или по умолчанию берем "Продукты"
            val targetTab = savedInstanceState?.getInt("SAVED_TAB") ?: R.id.nav_overview
            showMain(targetTab)
        }

        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_CODABAR,
                Barcode.FORMAT_ITF,
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_DATA_MATRIX
            )
            .build()
        barcodeScanner = BarcodeScanning.getClient(options)
    }

    private fun showLogin() {
        binding.bottomNavigation.visibility = View.GONE
        binding.fabScanner.visibility = View.GONE
        val loginBinding = ScreenLoginBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(loginBinding.root)

        var passwordVisible = false
        loginBinding.passwordToggle.setOnClickListener {
            passwordVisible = !passwordVisible
            loginBinding.passwordEditText.inputType = if (passwordVisible)
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else
                android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            loginBinding.passwordEditText.setSelection(loginBinding.passwordEditText.text.length)
            loginBinding.passwordToggle.setImageResource(
                if (passwordVisible) android.R.drawable.ic_menu_view else android.R.drawable.ic_menu_close_clear_cancel
            )
        }

        loginBinding.loginButton.setOnClickListener {
            val email = loginBinding.emailEditText.text.toString().trim()
            val password = loginBinding.passwordEditText.text.toString().trim()

            if (email.isNotEmpty() && password.isNotEmpty()) {
                performBackendLogin(email, password) { id, token, message ->
                    runOnUiThread {
                        if (id != null && token != null) {
                            userId = id
                            userToken = token
                            isLoggedIn = true

                            prefs.edit().apply {
                                putBoolean("is_logged_in", true)
                                putInt("user_id", id)
                                putString("user_token", token)
                                putString("user_email", email)
                                apply()
                            }

                            ProductRepository.init(this@MainActivity, id)
                            ActionHistoryRepository.init(this@MainActivity, id)
                            PendingSyncRepository.init(this@MainActivity, id)

                            loadUserInfoFromBackend(token)
                            showMain()
                        } else {
                            Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } else {
                Toast.makeText(this, "Заполните все поля", Toast.LENGTH_SHORT).show()
            }
        }
        loginBinding.registerLink.setOnClickListener {
            showRegister()
        }
        loginBinding.forgotPasswordLink.setOnClickListener {
            startActivity(Intent(this, ForgotPasswordActivity::class.java))
        }
    }

    private fun showRegister() {
        binding.bottomNavigation.visibility = View.GONE
        binding.fabScanner.visibility = View.GONE
        val registerBinding = ScreenRegisterBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(registerBinding.root)

        var password1Visible = false
        registerBinding.password1Toggle.setOnClickListener {
            password1Visible = !password1Visible
            registerBinding.editRegisterPassword.inputType = if (password1Visible)
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else
                android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            registerBinding.editRegisterPassword.setSelection(registerBinding.editRegisterPassword.text.length)
            registerBinding.password1Toggle.setImageResource(
                if (password1Visible) android.R.drawable.ic_menu_view else android.R.drawable.ic_menu_close_clear_cancel
            )
        }

        var password2Visible = false
        registerBinding.password2Toggle.setOnClickListener {
            password2Visible = !password2Visible
            registerBinding.editRegisterPasswordConfirm.inputType = if (password2Visible)
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else
                android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            registerBinding.editRegisterPasswordConfirm.setSelection(registerBinding.editRegisterPasswordConfirm.text.length)
            registerBinding.password2Toggle.setImageResource(
                if (password2Visible) android.R.drawable.ic_menu_view else android.R.drawable.ic_menu_close_clear_cancel
            )
        }

        registerBinding.registerButton.setOnClickListener {
            val name = registerBinding.editRegisterName.text.toString().trim()
            val email = registerBinding.editRegisterEmail.text.toString().trim()
            val password = registerBinding.editRegisterPassword.text.toString().trim()
            val passwordConfirm = registerBinding.editRegisterPasswordConfirm.text.toString().trim()

            if (name.isEmpty() || email.isEmpty() || password.isEmpty() || passwordConfirm.isEmpty()) {
                registerBinding.txtRegisterError.visibility = View.VISIBLE
                registerBinding.txtRegisterError.text = "Заполните все поля"
                return@setOnClickListener
            }

            if (password != passwordConfirm) {
                registerBinding.txtRegisterError.visibility = View.VISIBLE
                registerBinding.txtRegisterError.text = "Пароли не совпадают"
                return@setOnClickListener
            }

            registerBinding.txtRegisterError.visibility = View.VISIBLE
            registerBinding.txtRegisterError.text = "Отправляем код подтверждения..."

            lifecycleScope.launch(Dispatchers.IO) {
                val result = com.example.smartfrostapp.network.ApiClient.sendVerificationCode(email)
                runOnUiThread {
                    result.fold(
                        onSuccess = { message ->
                            val intent = android.content.Intent(this@MainActivity, VerificationActivity::class.java)
                            intent.putExtra("email", email)
                            intent.putExtra("name", name)
                            intent.putExtra("password", password)
                            startActivity(intent)
                        },
                        onFailure = { error ->
                            registerBinding.txtRegisterError.visibility = View.VISIBLE
                            registerBinding.txtRegisterError.text = error.message ?: "Ошибка отправки кода"
                        }
                    )
                }
            }
        }

        registerBinding.btnBackToLogin.setOnClickListener {
            showLogin()
        }
    }

    private fun showMain(targetTab: Int = R.id.nav_overview) {
        binding.bottomNavigation.visibility = View.VISIBLE
        binding.fabScanner.visibility = View.VISIBLE

        NotificationHelper.createChannel(this)
        NotificationScheduler.schedule(this)

        products.clear()

        val saved = ProductRepository.loadProducts()
        if (saved.isEmpty()) {
            val isFirstLaunch = prefs.getBoolean("has_shown_demo_user_$userId", false)
            if (!isFirstLaunch) {
                products.addAll(listOf(
                    Product("1", "Молоко 3.2%", "1 л", "Молочное", 3, "", manufactureDate = "20.10.23", expiryDate = "27.10.23", addedDate = "20.10.23"),
                    Product("2", "Куриная грудка", "500 г", "Мясо", 2, "", manufactureDate = "22.10.23", expiryDate = "24.10.23", addedDate = "22.10.23"),
                    Product("3", "Яблоки", "1.5 кг", "Фрукты", 14, "🍎", manufactureDate = "15.10.23", expiryDate = "29.10.23", addedDate = "15.10.23")
                ))
                prefs.edit().putBoolean("has_shown_demo_user_$userId", true).apply()
            }
        } else {
            products.addAll(saved)
        }

        if (binding.bottomNavigation.selectedItemId == targetTab) {
            when (targetTab) {
                R.id.nav_recipes -> showRecipes()
                R.id.nav_scanner -> showScanner()
                R.id.nav_profile -> showHistoryFromNav()
                R.id.nav_settings -> showSettings()
                else -> showProducts()
            }
        } else {
            binding.bottomNavigation.selectedItemId = targetTab
        }

        if (userToken.isNotEmpty()) {
            syncProductsFromBackend()
            flushPendingSync()
        }
    }

    private fun syncProductsFromBackend() {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = com.example.smartfrostapp.network.ApiClient.getItems(userToken)
            runOnUiThread {
                result.fold(
                    onSuccess = { backendProducts ->
                        val dateFormat = java.text.SimpleDateFormat("dd.MM.yy", Locale.getDefault())

                        val newProducts = mutableListOf<Product>()

                        for (bp in backendProducts) {
                            if (bp.deleted) continue

                            val expiryDateStr = bp.expiration?.let {
                                val parts = it.split("-")
                                if (parts.size == 3) "${parts[2].takeLast(2)}.${parts[1]}.${parts[0]}" else ""
                            } ?: ""

                            val expiryDays = if (expiryDateStr.isNotEmpty()) {
                                com.example.smartfrostapp.utils.calculateDaysRemaining(expiryDateStr)
                            } else 7

                            val quantityStr = if (bp.quantity % 1.0 == 0.0) bp.quantity.toInt().toString() else bp.quantity.toString()
                            newProducts.add(
                                Product(
                                    id = UUID.randomUUID().toString(),
                                    name = bp.name,
                                    quantity = "$quantityStr ${bp.unit}",
                                    category = bp.category ?: "Прочее",
                                    expiryDays = expiryDays,
                                    icon = com.example.smartfrostapp.utils.Constants.suggestIcon(bp.name),
                                    manufactureDate = bp.expiration?.let {
                                        try {
                                            dateFormat.format(java.text.SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(it) ?: java.util.Date())
                                        } catch (e: Exception) { "" }
                                    } ?: "",
                                    expiryDate = expiryDateStr,
                                    addedDate = dateFormat.format(java.util.Date()),
                                    backendId = bp.id
                                )
                            )
                        }

                        products.clear()
                        products.addAll(newProducts)
                        ProductRepository.saveProducts(products)
                        currentProductsBinding?.let {
                            setupCategoryChips(it)
                            applyFiltersAndSort(it)
                        }

                        if (recipesBindingRef != null && products.isNotEmpty()) {
                            loadRecipesFromBackend(recipesBindingRef!!)
                        }
                    },
                    onFailure = { error ->
                        if (error.message == "TOKEN_EXPIRED") {
                            handleTokenExpired()
                            return@fold
                        }
                        android.util.Log.e("SyncProducts", "Failed to load from backend: ${error.message}")
                    }
                )
            }
        }
    }

    private fun showProducts() {
        val productsBinding = ScreenProductsBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(productsBinding.root)
        currentProductsBinding = productsBinding

        setupCategoryChips(productsBinding)
        setupSearch(productsBinding)
        productsBinding.btnSortFilter.setOnClickListener {
            showSortFilterSheet(productsBinding)
        }
        applyFiltersAndSort(productsBinding)

        productsBinding.fabAddProduct.setOnClickListener {
            showProductDialog()
        }
    }

    private fun setupCategoryChips(productsBinding: ScreenProductsBinding) {
        productsBinding.categoryChipGroup.removeAllViews()

        val allChip = layoutInflater.inflate(R.layout.chip_category, productsBinding.categoryChipGroup, false) as Chip
        allChip.text = "Все"
        allChip.isChecked = true
        allChip.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                selectedCategoryFilters.clear()
                applyFiltersAndSort(productsBinding)
            }
        }
        productsBinding.categoryChipGroup.addView(allChip)

        val userCategories = products.map { it.category }.distinct().sorted()

        userCategories.forEach { category ->
            val chip = layoutInflater.inflate(R.layout.chip_category, productsBinding.categoryChipGroup, false) as Chip
            chip.text = category
            chip.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    selectedCategoryFilters.add(category)
                    allChip.isChecked = false
                } else {
                    selectedCategoryFilters.remove(category)
                    if (selectedCategoryFilters.isEmpty()) {
                        allChip.isChecked = true
                    }
                }
                applyFiltersAndSort(productsBinding)
            }
            productsBinding.categoryChipGroup.addView(chip)
        }
    }

    private fun setupSearch(productsBinding: ScreenProductsBinding) {
        productsBinding.searchEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim() ?: ""
                applyFiltersAndSort(productsBinding)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun applyFiltersAndSort(productsBinding: ScreenProductsBinding) {
        var filtered = products.filter { product ->
            val matchesSearch = searchQuery.isEmpty() ||
                    product.name.contains(searchQuery, ignoreCase = true) ||
                    product.quantity.contains(searchQuery, ignoreCase = true)
            val matchesCategory = selectedCategoryFilters.isEmpty() || selectedCategoryFilters.contains(product.category)
            matchesSearch && matchesCategory
        }

        val items = when (selectedSort) {
            "expiry" -> {
                val sorted = if (sortAscending) filtered.sortedBy { it.expiryDays } else filtered.sortedByDescending { it.expiryDays }
                buildCategoryGroupedItems(sorted)
            }
            "name" -> {
                val sorted = if (sortAscending) filtered.sortedBy { it.name.lowercase() } else filtered.sortedByDescending { it.name.lowercase() }
                sorted.map { ProductListItem.ProductItem(it) }
            }
            "category" -> {
                val sorted = if (sortAscending) filtered.sortedBy { it.category.lowercase() } else filtered.sortedByDescending { it.category.lowercase() }
                buildCategoryGroupedItems(sorted)
            }
            "expired" -> {
                filtered.filter { it.expiryDays < 0 }.sortedBy { it.expiryDays }
                    .map { ProductListItem.ProductItem(it) }
            }
            else -> {
                filtered.map { ProductListItem.ProductItem(it) }
            }
        }

        val productAdapter = ProductAdapter(
            items = items,
            onUpdateClick = { updated ->
                val index = products.indexOfFirst { it.id == updated.id }
                if (index != -1) {
                    products[index] = updated
                    ProductRepository.saveProducts(products)
                    logAction(ActionType.EDITED, updated)
                    syncUpdateProductToBackend(updated)
                    setupCategoryChips(productsBinding)
                    applyFiltersAndSort(productsBinding)
                }
            },
            onDeleteClick = { productToDelete ->
                logAction(ActionType.DELETED, productToDelete)
                syncDeleteProductToBackend(productToDelete.backendId)
                products.remove(productToDelete)
                ProductRepository.saveProducts(products)
                setupCategoryChips(productsBinding)
                applyFiltersAndSort(productsBinding)
            },
            onEditClick = { productToEdit ->
                showProductDialog(productToEdit)
            }
        )

        productsBinding.productsRecyclerView.apply {
            val scrollState = layoutManager?.onSaveInstanceState()
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = productAdapter
            layoutManager?.onRestoreInstanceState(scrollState)
        }
    }

    private fun buildCategoryGroupedItems(products: List<Product>): List<ProductListItem> {
        val grouped = products.groupBy { it.category }
        val items = mutableListOf<ProductListItem>()
        grouped.forEach { (category, productsInCategory) ->
            items.add(ProductListItem.CategoryHeader(category))
            productsInCategory.forEach { items.add(ProductListItem.ProductItem(it)) }
        }
        return items
    }

    private fun showSortFilterSheet(productsBinding: ScreenProductsBinding) {
        val sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_sort_filter, null)
        val bottomSheet = BottomSheetDialog(this)
        bottomSheet.setContentView(sheetView)

        val chipGroup = sheetView.findViewById<com.google.android.material.chip.ChipGroup>(R.id.sort_chip_group)
        val btnDirection = sheetView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_sort_direction)

        fun updateDirectionButton() {
            btnDirection.text = if (sortAscending) "↑ По возрастанию" else "↓ По убыванию"
        }
        updateDirectionButton()

        when (selectedSort) {
            "name" -> chipGroup.check(R.id.chip_name)
            "expiry" -> chipGroup.check(R.id.chip_expiry)
            "category" -> chipGroup.check(R.id.chip_category)
            "expired" -> chipGroup.check(R.id.chip_expired)
            else -> chipGroup.check(R.id.chip_default)
        }

        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                selectedSort = when (checkedIds[0]) {
                    R.id.chip_name -> "name"
                    R.id.chip_expiry -> "expiry"
                    R.id.chip_category -> "category"
                    R.id.chip_expired -> "expired"
                    else -> "default"
                }
                applyFiltersAndSort(productsBinding)
            }
        }

        btnDirection.setOnClickListener {
            sortAscending = !sortAscending
            updateDirectionButton()
            applyFiltersAndSort(productsBinding)
        }

        sheetView.findViewById<ImageButton>(R.id.btn_close_sheet).setOnClickListener {
            bottomSheet.dismiss()
        }

        bottomSheet.show()
    }

    private fun showProductDialog(productToEdit: Product? = null, barcode: String? = null, barcodeProduct: BarcodeProduct? = null) {
        val dialogBinding = DialogAddProductNewBinding.inflate(LayoutInflater.from(this))
        val isEdit = productToEdit != null
        var selectedIcon = if (isEdit) productToEdit!!.icon else (barcodeProduct?.icon ?: "📦")
        var selectedProductCategory = if (isEdit) productToEdit!!.category else (barcodeProduct?.category ?: categories[0])
        var selectedUnit = if (isEdit) {
            val parts = productToEdit!!.quantity.split(" ")
            parts.getOrNull(1) ?: "шт"
        } else if (barcodeProduct != null) {
            barcodeProduct.unit
        } else {
            "шт"
        }
        var suggestionAdapter: SuggestionAdapter? = null

        dialogBinding.selectedIcon.text = selectedIcon
        dialogBinding.txtQuantityValue.text = "1 $selectedUnit"

        fun showDetails() {
            dialogBinding.productDetailsSection.visibility = View.VISIBLE
        }

        fun buildCategoryChips() {
            dialogBinding.categoryChipGroup.removeAllViews()
            categories.forEach { category ->
                val chip = layoutInflater.inflate(R.layout.chip_category, dialogBinding.categoryChipGroup, false) as Chip
                chip.text = category
                chip.isChecked = category == selectedProductCategory
                chip.setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) {
                        selectedProductCategory = category
                    }
                }
                if (categories.size > 1) {
                    chip.closeIcon = resources.getDrawable(android.R.drawable.ic_menu_close_clear_cancel, theme)
                    chip.setOnCloseIconClickListener {
                        val idx = categories.indexOf(category)
                        categories.remove(category)
                        if (selectedProductCategory == category) {
                            selectedProductCategory = categories.getOrNull(0) ?: categories[0]
                        }
                        buildCategoryChips()
                    }
                }
                dialogBinding.categoryChipGroup.addView(chip)
            }
        }

        fun applyTemplateToUI(template: ProductTemplate) {
            selectedIcon = template.icon
            selectedProductCategory = template.category
            selectedUnit = template.defaultUnit
            dialogBinding.selectedIcon.text = selectedIcon
            dialogBinding.editProductName.setText(template.name)
            dialogBinding.txtQuantityValue.text = "${template.defaultQuantity} ${template.defaultUnit}"
            buildCategoryChips()

            val cal = Calendar.getInstance()
            val dateFormat = SimpleDateFormat("dd.MM.yy", Locale.getDefault())
            dialogBinding.editManufactureDate.setText(dateFormat.format(cal.time))
            cal.add(Calendar.DAY_OF_YEAR, template.defaultShelfLifeDays)
            dialogBinding.editExpiryDate.setText(dateFormat.format(cal.time))

            showDetails()
            dialogBinding.suggestionsRecyclerView.visibility = View.GONE
        }

        dialogBinding.suggestionsRecyclerView.layoutManager = LinearLayoutManager(this)
        suggestionAdapter = SuggestionAdapter(emptyList(),
            onItemClick = { template ->
                applyTemplateToUI(template)
            },
            onDeleteClick = { template ->
                UserProductTemplates.deleteTemplate(template)
                val currentSuggestions = UserProductTemplates.getAllTemplates().filter { t ->
                    t != template && t.name.contains(dialogBinding.editProductName.text.toString(), ignoreCase = true)
                }.take(20)
                suggestionAdapter?.updateSuggestions(currentSuggestions)
            }
        )
        dialogBinding.suggestionsRecyclerView.adapter = suggestionAdapter

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .setCancelable(true)
            .create()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.show()

        dialogBinding.btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        if (isEdit) {
            dialogBinding.editProductName.setText(productToEdit?.name)
            dialogBinding.selectedIcon.text = selectedIcon
            val qtyParts = productToEdit?.quantity?.split(" ") ?: listOf("1", "шт")
            val amount = qtyParts[0]
            val unit = qtyParts.getOrNull(1) ?: "шт"
            dialogBinding.txtQuantityValue.text = "$amount $unit"
            selectedUnit = unit
            dialogBinding.editManufactureDate.setText(productToEdit?.manufactureDate)
            dialogBinding.editExpiryDate.setText(productToEdit?.expiryDate)
            buildCategoryChips()
            showDetails()
            dialogBinding.suggestionsRecyclerView.visibility = View.GONE
        } else if (barcodeProduct != null) {
            dialogBinding.editProductName.setText(barcodeProduct.productName)
            dialogBinding.selectedIcon.text = selectedIcon
            dialogBinding.txtQuantityValue.text = "${barcodeProduct.quantity} ${barcodeProduct.unit}"
            selectedUnit = barcodeProduct.unit

            val cal = Calendar.getInstance()
            val dateFormat = SimpleDateFormat("dd.MM.yy", Locale.getDefault())
            dialogBinding.editManufactureDate.setText(dateFormat.format(cal.time))
            cal.add(Calendar.DAY_OF_YEAR, barcodeProduct.expiryDays)
            dialogBinding.editExpiryDate.setText(dateFormat.format(cal.time))

            buildCategoryChips()
            showDetails()
            dialogBinding.suggestionsRecyclerView.visibility = View.GONE
        } else {
            buildCategoryChips()
        }

        dialogBinding.editProductName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim() ?: ""
                if (query.isNotEmpty()) {
                    showDetails()
                } else {
                    if (!isEdit) dialogBinding.productDetailsSection.visibility = View.GONE
                }

                var templateMatched = false
                if (query.length >= 2) {
                    val filtered = UserProductTemplates.getAllTemplates().filter {
                        it.name.equals(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true)
                    }.take(20)

                    if (filtered.isNotEmpty()) {
                        suggestionAdapter?.updateSuggestions(filtered)
                        dialogBinding.suggestionsRecyclerView.visibility = View.VISIBLE

                        val exactMatch = filtered.firstOrNull { it.name.equals(query, ignoreCase = true) }
                        val firstMatch = exactMatch ?: filtered.firstOrNull()
                        if (firstMatch != null && !isEdit) {
                            selectedIcon = firstMatch.icon
                            selectedProductCategory = firstMatch.category
                            selectedUnit = firstMatch.defaultUnit
                            dialogBinding.selectedIcon.text = selectedIcon
                            dialogBinding.txtQuantityValue.text = "${firstMatch.defaultQuantity} ${firstMatch.defaultUnit}"
                            buildCategoryChips()
                            templateMatched = true
                        }
                    } else {
                        dialogBinding.suggestionsRecyclerView.visibility = View.GONE
                    }
                } else {
                    dialogBinding.suggestionsRecyclerView.visibility = View.GONE
                }

                val suggestedIcon = Constants.suggestIcon(query)
                if (suggestedIcon != "📦" && !templateMatched) {
                    selectedIcon = suggestedIcon
                    dialogBinding.selectedIcon.text = selectedIcon
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialogBinding.selectedIcon.setOnClickListener {
            val pickerBinding = DialogIconPickerBinding.inflate(LayoutInflater.from(this))
            val alertDialog = AlertDialog.Builder(this).setView(pickerBinding.root).create()

            pickerBinding.iconRecyclerView.adapter = IconAdapter(Constants.ALL_ICONS) { icon ->
                selectedIcon = icon
                dialogBinding.selectedIcon.text = selectedIcon
                alertDialog.dismiss()
            }
            alertDialog.show()
        }

        val dateSetListener = { dateField: EditText ->
            val calendar = Calendar.getInstance()
            DatePickerDialog(this, { _, year, month, day ->
                val selectedDate = Calendar.getInstance()
                selectedDate.set(year, month, day)
                val format = SimpleDateFormat("dd.MM.yy", Locale.getDefault())
                dateField.setText(format.format(selectedDate.time))
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
        }

        dialogBinding.editManufactureDate.setOnClickListener { dateSetListener(dialogBinding.editManufactureDate) }
        dialogBinding.editExpiryDate.setOnClickListener { dateSetListener(dialogBinding.editExpiryDate) }

        dialogBinding.btnOpenQuantitySelector.setOnClickListener {
            showQuantitySelector(dialogBinding.txtQuantityValue, selectedUnit) { amount, unit ->
                dialogBinding.txtQuantityValue.text = "$amount $unit"
                selectedUnit = unit
            }
        }

        dialogBinding.btnAddCategory.setOnClickListener {
            val entryBinding = DialogAddCategoryBinding.inflate(LayoutInflater.from(this))
            AlertDialog.Builder(this)
                .setTitle(R.string.add_category)
                .setView(entryBinding.root)
                .setPositiveButton(R.string.save) { _, _ ->
                    val newCat = entryBinding.editCategoryName.text.toString()
                    if (newCat.isNotBlank() && !categories.contains(newCat)) {
                        categories.add(newCat)
                        selectedProductCategory = newCat
                        buildCategoryChips()
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        dialogBinding.btnSaveProduct.setOnClickListener {
            val name = dialogBinding.editProductName.text.toString()
            val qtyText = dialogBinding.txtQuantityValue.text.toString()
            val qtyParts = qtyText.split(" ")
            val qty = qtyParts.firstOrNull() ?: "1"
            val unit = qtyParts.getOrNull(1) ?: selectedUnit
            val mDate = dialogBinding.editManufactureDate.text.toString()
            val eDate = dialogBinding.editExpiryDate.text.toString()

            val expiryDays = calculateDaysRemaining(eDate)

            if (name.isNotEmpty()) {
                if (isEdit) {
                    val index = products.indexOfFirst { it.id == productToEdit?.id }
                    if (index != -1) {
                        products[index] = productToEdit!!.copy(
                            name = name,
                            quantity = "$qty $unit",
                            category = selectedProductCategory,
                            icon = selectedIcon,
                            manufactureDate = mDate,
                            expiryDate = eDate,
                            expiryDays = expiryDays
                        )
                    }
                    ProductRepository.saveProducts(products)
                    syncUpdateProductToBackend(products[index])
                    currentProductsBinding?.let {
                        setupCategoryChips(it)
                        applyFiltersAndSort(it)
                    }
                    dialog.dismiss()
                } else {
                    val cal = Calendar.getInstance()
                    val dateFormat = SimpleDateFormat("dd.MM.yy", Locale.getDefault())
                    val addedDate = dateFormat.format(cal.time)
                    val newProduct = Product(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        quantity = "$qty $unit",
                        category = selectedProductCategory,
                        expiryDays = expiryDays,
                        icon = selectedIcon,
                        manufactureDate = mDate,
                        expiryDate = eDate,
                        addedDate = addedDate
                    )
                    products.add(newProduct)
                    ProductRepository.saveProducts(products)
                    logAction(ActionType.ADDED, newProduct)
                    syncAddProductToBackend(newProduct)
                    UserProductTemplates.saveTemplate(
                        ProductTemplate(name, selectedIcon, expiryDays, selectedProductCategory),
                        qty,
                        unit
                    )

                    if (barcode != null) {
                        val barcodeProductSave = BarcodeProduct(
                            barcode = barcode,
                            productName = name,
                            quantity = qty,
                            unit = unit,
                            category = selectedProductCategory,
                            icon = selectedIcon,
                            expiryDays = expiryDays
                        )
                        BarcodeRepository.saveBarcodeProduct(barcodeProductSave)
                    }

                    currentProductsBinding?.let {
                        setupCategoryChips(it)
                        applyFiltersAndSort(it)
                    }

                    selectedIcon = "📦"
                    selectedProductCategory = categories[0]
                    selectedUnit = "шт"
                    dialogBinding.selectedIcon.text = "📦"
                    dialogBinding.editProductName.setText("")
                    dialogBinding.txtQuantityValue.text = "1 шт"
                    dialogBinding.editManufactureDate.setText("")
                    dialogBinding.editExpiryDate.setText("")
                    dialogBinding.productDetailsSection.visibility = View.GONE
                    dialogBinding.suggestionsRecyclerView.visibility = View.GONE
                    buildCategoryChips()

                    dialogBinding.editProductName.requestFocus()
                }
            }
        }

        dialogBinding.editProductName.post {
            dialogBinding.editProductName.requestFocus()
        }
    }

    private fun showQuantitySelector(
        targetTextView: android.widget.TextView,
        currentUnit: String,
        onSelected: (String, String) -> Unit
    ) {
        val qtyBinding = DialogQuantitySelectorBinding.inflate(LayoutInflater.from(this))
        val dialog = AlertDialog.Builder(this).setView(qtyBinding.root).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val values = listOf("0.1", "0.2", "0.25", "0.3", "0.4", "0.5", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "100", "200", "500", "750", "1000", "1250", "1500")
        val unitsList = listOf(getString(R.string.unit_gram), getString(R.string.unit_kilo), getString(R.string.unit_liter), getString(R.string.unit_ml), getString(R.string.unit_pcs))

        val currentText = targetTextView.text.toString()
        val currentAmount = currentText.split(" ").firstOrNull() ?: "1"

        qtyBinding.editAmount.setText(currentAmount)
        qtyBinding.txtUnit.text = if (currentUnit.isEmpty()) getString(R.string.unit_kilo) else currentUnit

        values.forEach { value ->
            val tv = TextView(this).apply {
                text = value
                textSize = 18f
                setPadding(0, 16, 0, 16)
                gravity = android.view.Gravity.CENTER
                setOnClickListener {
                    qtyBinding.editAmount.setText(value)
                }
            }
            qtyBinding.valuesColumn.addView(tv)
        }

        unitsList.forEach { unit ->
            val tv = TextView(this).apply {
                text = unit
                textSize = 18f
                setPadding(0, 16, 0, 16)
                gravity = android.view.Gravity.CENTER
                setOnClickListener {
                    qtyBinding.txtUnit.text = unit
                }
            }
            qtyBinding.unitsColumn.addView(tv)
        }

        qtyBinding.btnSave.setOnClickListener {
            val amount = qtyBinding.editAmount.text.toString()
            val unit = qtyBinding.txtUnit.text.toString()
            targetTextView.text = "$amount $unit"
            onSelected(amount, unit)
            dialog.dismiss()
        }

        qtyBinding.btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun showCategoryPicker(current: String, onSelected: (String) -> Unit) {
        val pickerBinding = DialogCategoryPickerBinding.inflate(LayoutInflater.from(this))
        val dialog = AlertDialog.Builder(this).setView(pickerBinding.root).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val scroll = android.widget.ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        scroll.addView(container)

        pickerBinding.categoryRecyclerView.visibility = View.GONE
        (pickerBinding.root.getChildAt(0) as LinearLayout).addView(scroll, 2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        fun updateList(query: String = "") {
            container.removeAllViews()
            val primaryColor = try {
                getColor(com.google.android.material.R.color.material_dynamic_primary50)
            } catch (e: Exception) {
                android.graphics.Color.parseColor("#6750A4")
            }
            categories.filter { it.contains(query, ignoreCase = true) }.forEach { category ->
                val item = TextView(this).apply {
                    text = category
                    textSize = 18f
                    setPadding(32, 48, 32, 48)
                    setTextColor(if (category == current) primaryColor else android.graphics.Color.BLACK)
                    setOnClickListener {
                        onSelected(category)
                        dialog.dismiss()
                    }
                }
                container.addView(item)
                container.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
                    setBackgroundColor(android.graphics.Color.parseColor("#EEEEEE"))
                })
            }
        }

        updateList()

        pickerBinding.editSearchCategory.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateList(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        pickerBinding.btnClosePicker.setOnClickListener { dialog.dismiss() }

        pickerBinding.btnAddNewCategory.setOnClickListener {
            val entryBinding = DialogAddCategoryBinding.inflate(LayoutInflater.from(this))
            AlertDialog.Builder(this)
                .setTitle(R.string.add_category)
                .setView(entryBinding.root)
                .setPositiveButton(R.string.save) { _, _ ->
                    val newCat = entryBinding.editCategoryName.text.toString()
                    if (newCat.isNotBlank() && !categories.contains(newCat)) {
                        categories.add(newCat)
                        onSelected(newCat)
                        currentProductsBinding?.let {
                            applyFiltersAndSort(it)
                        }
                        dialog.dismiss()
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        dialog.show()
    }

    private fun showHistory(scrollPosition: Int = 0) {
        val historyBinding = ScreenHistoryBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(historyBinding.root)

        val history = ActionHistoryRepository.loadHistory()
        historyBinding.emptyHistoryText.visibility = if (history.isEmpty()) View.VISIBLE else View.GONE
        historyBinding.historyRecyclerView.visibility = if (history.isEmpty()) View.GONE else View.VISIBLE

        val adapter = HistoryAdapter(history) { entry ->
            if (entry.type == ActionType.DELETED) {
                restoreDeletedProduct(entry)
            }
        }
        historyBinding.historyRecyclerView.adapter = adapter
        historyBinding.historyRecyclerView.layoutManager = LinearLayoutManager(this)

        historyBinding.historyRecyclerView.post {
            historyBinding.historyRecyclerView.scrollToPosition(scrollPosition)
        }

        historyBinding.toolbarHistory.setNavigationOnClickListener {
            binding.bottomNavigation.selectedItemId = R.id.nav_overview
        }
    }

    private fun showStatistics() {
        val statsBinding = ScreenStatisticsBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(statsBinding.root)

        var period = "month"

        fun renderStats() {
            val history = ActionHistoryRepository.loadHistory()
            val now = System.currentTimeMillis()
            val cutoff = when (period) {
                "week" -> now - 7L * 24 * 60 * 60 * 1000
                else -> now - 30L * 24 * 60 * 60 * 1000
            }

            val filtered = history.filter { it.timestamp >= cutoff }

            if (filtered.isEmpty()) {
                statsBinding.txtEmptyStats.visibility = View.VISIBLE
                statsBinding.txtTotalAdded.visibility = View.GONE
                statsBinding.txtTotalDeleted.visibility = View.GONE
                statsBinding.topProductsContainer.visibility = View.GONE
                statsBinding.categoriesContainer.visibility = View.GONE
                return
            }

            statsBinding.txtEmptyStats.visibility = View.GONE
            statsBinding.txtTotalAdded.visibility = View.VISIBLE
            statsBinding.txtTotalDeleted.visibility = View.VISIBLE
            statsBinding.topProductsContainer.visibility = View.VISIBLE
            statsBinding.categoriesContainer.visibility = View.VISIBLE

            val addedCount = filtered.count { it.type == ActionType.ADDED }
            val deletedCount = filtered.count { it.type == ActionType.DELETED }
            statsBinding.txtTotalAdded.text = addedCount.toString()
            statsBinding.txtTotalDeleted.text = deletedCount.toString()

            val productCounts = mutableMapOf<String, Int>()
            val categoryCounts = mutableMapOf<String, Int>()
            filtered.forEach { entry ->
                productCounts[entry.productName] = productCounts.getOrDefault(entry.productName, 0) + 1
                try {
                    val json = JSONObject(entry.productJson)
                    val category = json.optString("category", "Неизвестно")
                    categoryCounts[category] = categoryCounts.getOrDefault(category, 0) + 1
                } catch (_: Exception) {
                    categoryCounts["Неизвестно"] = categoryCounts.getOrDefault("Неизвестно", 0) + 1
                }
            }

            val topProducts = productCounts.entries.sortedByDescending { it.value }.take(5)
            statsBinding.topProductsContainer.removeAllViews()
            topProducts.forEachIndexed { index, (name, count) ->
                val row = layoutInflater.inflate(com.example.smartfrostapp.R.layout.row_stat_item, statsBinding.topProductsContainer, false)
                val txtName = row.findViewById<android.widget.TextView>(com.example.smartfrostapp.R.id.txt_stat_name)
                val txtCount = row.findViewById<android.widget.TextView>(com.example.smartfrostapp.R.id.txt_stat_count)
                val txtRank = row.findViewById<android.widget.TextView>(com.example.smartfrostapp.R.id.txt_stat_rank)
                txtName.text = name
                txtCount.text = "$count"
                txtRank.text = "${index + 1}"
                statsBinding.topProductsContainer.addView(row)
            }

            val topCategories = categoryCounts.entries.sortedByDescending { it.value }
            statsBinding.categoriesContainer.removeAllViews()
            topCategories.forEach { (category, count) ->
                val row = layoutInflater.inflate(com.example.smartfrostapp.R.layout.row_stat_item, statsBinding.categoriesContainer, false)
                val txtName = row.findViewById<android.widget.TextView>(com.example.smartfrostapp.R.id.txt_stat_name)
                val txtCount = row.findViewById<android.widget.TextView>(com.example.smartfrostapp.R.id.txt_stat_count)
                val txtRank = row.findViewById<android.widget.TextView>(com.example.smartfrostapp.R.id.txt_stat_rank)
                txtName.text = category
                txtCount.text = "$count"
                txtRank.visibility = View.GONE
                statsBinding.categoriesContainer.addView(row)
            }
        }

        statsBinding.btnPeriodWeek.setOnClickListener {
            period = "week"
            statsBinding.btnPeriodWeek.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(com.example.smartfrostapp.R.color.primary_blue))
            statsBinding.btnPeriodWeek.setTextColor(getColor(com.example.smartfrostapp.R.color.white))
            statsBinding.btnPeriodMonth.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            statsBinding.btnPeriodMonth.setTextColor(getColor(com.example.smartfrostapp.R.color.text_secondary))
            renderStats()
        }

        statsBinding.btnPeriodMonth.setOnClickListener {
            period = "month"
            statsBinding.btnPeriodMonth.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(com.example.smartfrostapp.R.color.primary_blue))
            statsBinding.btnPeriodMonth.setTextColor(getColor(com.example.smartfrostapp.R.color.white))
            statsBinding.btnPeriodWeek.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            statsBinding.btnPeriodWeek.setTextColor(getColor(com.example.smartfrostapp.R.color.text_secondary))
            renderStats()
        }

        renderStats()
    }

    private fun showHistoryFromNav() {
        val historyBinding = ScreenHistoryBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(historyBinding.root)

        val history = ActionHistoryRepository.loadHistory()
        historyBinding.emptyHistoryText.visibility = if (history.isEmpty()) View.VISIBLE else View.GONE
        historyBinding.historyRecyclerView.visibility = if (history.isEmpty()) View.GONE else View.VISIBLE

        val adapter = HistoryAdapter(history) { entry ->
            if (entry.type == ActionType.DELETED) {
                restoreDeletedProduct(entry)
            }
        }
        historyBinding.historyRecyclerView.adapter = adapter
        historyBinding.historyRecyclerView.layoutManager = LinearLayoutManager(this)

        historyBinding.toolbarHistory.setNavigationOnClickListener {
            binding.bottomNavigation.selectedItemId = R.id.nav_overview
        }
    }

    private fun loadRecipesFromBackend(recipesBinding: ScreenRecipesBinding) {
        val token = prefs.getString("user_token", "") ?: ""
        if (token.isEmpty() || products.isEmpty()) {
            runOnUiThread {
                recipesBinding.recipeProgress.visibility = View.GONE
                recipesBinding.emptyRecipesText.visibility = View.VISIBLE
                recipesBinding.emptyRecipesText.text = "Добавьте продукты, чтобы увидеть рецепты"
            }
            return
        }

        lifecycleScope.launch {
            val result = ApiClient.getRecipes(token)
            runOnUiThread {
                recipesBinding.recipeProgress.visibility = View.GONE
                if (result.isSuccess) {
                    val rawRecipes = result.getOrNull() ?: emptyList()
                    allRecipes = recalculateMatchPercents(rawRecipes)
                    if (allRecipes.isEmpty()) {
                        recipesBinding.emptyRecipesText.visibility = View.VISIBLE
                        recipesBinding.emptyRecipesText.text = "Рецепты не найдены"
                    } else {
                        applyRecipeFilter(recipesBinding)
                    }
                } else {
                    recipesBinding.emptyRecipesText.visibility = View.VISIBLE
                    recipesBinding.emptyRecipesText.text = "Ошибка загрузки: ${result.exceptionOrNull()?.message}"
                }
            }
        }
    }

    private fun showRecipes() {
        val recipesBinding = ScreenRecipesBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(recipesBinding.root)
        recipesBindingRef = recipesBinding

        recipesBinding.recipesRecyclerView.visibility = View.GONE
        recipesBinding.emptyRecipesText.visibility = View.GONE
        recipesBinding.recipeProgress.visibility = View.VISIBLE

        recipesBinding.recipeFilterChipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                recipeFilterMode = when (checkedIds[0]) {
                    R.id.chip_can_cook -> "can_cook"
                    R.id.chip_need_1_2 -> "need_1_2"
                    else -> "all"
                }
                applyRecipeFilter(recipesBinding)
            }
        }

        recipesBinding.btnAiRecipe.setOnClickListener {
            generateAiRecipe(recipesBinding)
        }

        if (products.isNotEmpty()) {
            loadRecipesFromBackend(recipesBinding)
        } else {
            recipesBinding.recipeProgress.visibility = View.GONE
            recipesBinding.emptyRecipesText.visibility = View.VISIBLE
            recipesBinding.emptyRecipesText.text = "Добавьте продукты, чтобы увидеть рецепты"
            lifecycleScope.launch {
                delay(1000)
                if (products.isNotEmpty() && recipesBindingRef != null) {
                    loadRecipesFromBackend(recipesBindingRef!!)
                }
            }
        }
    }

    private fun recalculateMatchPercents(recipes: List<ApiClient.RecipeResponse>): List<ApiClient.RecipeResponse> {
        val userProductNames = products.map { it.name.lowercase().trim() }

        fun isSimilar(a: String, b: String): Boolean {
            if (a == b) return true
            if (a.isEmpty() || b.isEmpty()) return false
            if (a.contains(b) || b.contains(a)) return true
            val shorter = if (a.length < b.length) a else b
            val longer = if (a.length < b.length) b else a
            if (longer.length <= 3) return false
            val dist = levenshtein(shorter, longer)
            val similarity = 1.0 - dist.toDouble() / longer.length
            return similarity >= 0.7
        }

        return recipes.map { recipe ->
            val totalRequired = recipe.ingredients.count { !it.optional }
            val matched = recipe.ingredients.count { ing ->
                !ing.optional && userProductNames.any { user -> isSimilar(user, ing.name.lowercase().trim()) }
            }
            val matchPercent = if (totalRequired > 0) (matched * 100 / totalRequired) else 0
            val missing = recipe.ingredients.filter { ing ->
                !ing.optional && userProductNames.none { user -> isSimilar(user, ing.name.lowercase().trim()) }
            }.map { it.name }
            recipe.copy(matchPercent = matchPercent, missingIngredients = missing)
        }.sortedByDescending { it.matchPercent }
    }

    private fun levenshtein(s1: String, s2: String): Int {
        val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
        for (i in 0..s1.length) dp[i][0] = i
        for (j in 0..s2.length) dp[0][j] = j
        for (i in 1..s1.length) {
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
            }
        }
        return dp[s1.length][s2.length]
    }

    private fun applyRecipeFilter(recipesBinding: ScreenRecipesBinding) {
        val filtered = when (recipeFilterMode) {
            "can_cook" -> allRecipes.filter { it.matchPercent >= 80 }
            "need_1_2" -> allRecipes.filter { it.matchPercent in 50..79 }
            else -> allRecipes
        }

        recipesBinding.recipesRecyclerView.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        recipesBinding.emptyRecipesText.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        if (filtered.isEmpty()) {
            recipesBinding.emptyRecipesText.text = when (recipeFilterMode) {
                "can_cook" -> "Нет рецептов, которые можно приготовить прямо сейчас"
                "need_1_2" -> "Нет рецептов, где не хватает 1-2 ингредиентов"
                else -> "Нет рецептов"
            }
        }

        val adapter = RecipeAdapter(filtered) { recipe ->
            showRecipeDetail(recipe)
        }
        recipesBinding.recipesRecyclerView.adapter = adapter
        recipesBinding.recipesRecyclerView.layoutManager = LinearLayoutManager(this)
    }

    private fun showRecipeDetail(recipe: ApiClient.RecipeResponse) {
        val detailBinding = ScreenRecipeDetailBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(detailBinding.root)

        detailBinding.recipeDetailName.text = recipe.name
        detailBinding.recipeDetailIcon.text = recipe.icon
        detailBinding.recipeDetailCookTime.text = "⏱ ${recipe.cookTimeMinutes} минут"
        detailBinding.recipeDetailServings.text = "🍽 ${recipe.servings} порций"
        detailBinding.recipeDetailDescription.text = recipe.description
        detailBinding.recipeDetailInstructions.text = recipe.instructions

        val totalIngredients = recipe.ingredients.size
        val missingCount = recipe.missingIngredients.size
        val matchedCount = totalIngredients - missingCount
        detailBinding.recipeDetailMatch.text = "✅ $matchedCount из $totalIngredients"

        val userProductNames = products.map { it.name.lowercase().trim() }

        fun isSimilarInDetail(a: String, b: String): Boolean {
            if (a == b) return true
            if (a.isEmpty() || b.isEmpty()) return false
            if (a.contains(b) || b.contains(a)) return true
            val shorter = if (a.length < b.length) a else b
            val longer = if (a.length < b.length) b else a
            if (longer.length <= 3) return false
            val dist = levenshtein(shorter, longer)
            val similarity = 1.0 - dist.toDouble() / longer.length
            return similarity >= 0.7
        }

        recipe.ingredients.forEach { ing ->
            val hasProduct = userProductNames.any { user -> isSimilarInDetail(user, ing.name.lowercase().trim()) }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 8, 0, 8)
            }

            val checkMark = TextView(this).apply {
                text = if (hasProduct || ing.optional) "✓" else "✗"
                textSize = 16f
                setTextColor(if (hasProduct || ing.optional) getColor(R.color.recipe_progress_green) else getColor(R.color.recipe_progress_red))
                layoutParams = LinearLayout.LayoutParams(40, LinearLayout.LayoutParams.WRAP_CONTENT)
            }

            val nameText = TextView(this).apply {
                text = "${ing.name} (${ing.quantity})"
                textSize = 14f
                setTextColor(getColor(R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val categoryText = TextView(this).apply {
                text = ing.category
                textSize = 11f
                setTextColor(getColor(R.color.text_secondary))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }

            row.addView(checkMark)
            row.addView(nameText)
            row.addView(categoryText)
            detailBinding.recipeIngredientsList.addView(row)
        }

        detailBinding.btnBack.setOnClickListener {
            binding.bottomNavigation.selectedItemId = R.id.nav_recipes
        }
    }

    private fun generateAiRecipe(recipesBinding: ScreenRecipesBinding) {
        val token = prefs.getString("user_token", "") ?: ""
        if (token.isEmpty()) {
            Toast.makeText(this, "Необходима авторизация", Toast.LENGTH_SHORT).show()
            return
        }

        recipesBinding.recipeProgress.visibility = View.VISIBLE
        recipesBinding.recipesRecyclerView.visibility = View.GONE
        recipesBinding.emptyRecipesText.visibility = View.GONE

        lifecycleScope.launch {
            val result = ApiClient.generateRecipe(token, products)
            runOnUiThread {
                recipesBinding.recipeProgress.visibility = View.GONE
                if (result.isSuccess) {
                    val newRecipes = result.getOrNull() ?: emptyList()
                    if (newRecipes.isNotEmpty()) {
                        val recalculated = recalculateMatchPercents(newRecipes)
                        val existingNames = allRecipes.map { it.name.lowercase() }.toSet()
                        val uniqueNew = recalculated.filter { it.name.lowercase() !in existingNames }
                        allRecipes = uniqueNew + allRecipes
                        applyRecipeFilter(recipesBinding)
                        Toast.makeText(this@MainActivity, "Сгенерировано рецептов: ${uniqueNew.size}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@MainActivity, "Рецепты не сгенерированы", Toast.LENGTH_SHORT).show()
                        applyRecipeFilter(recipesBinding)
                    }
                } else {
                    Toast.makeText(this@MainActivity, "Ошибка: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                    applyRecipeFilter(recipesBinding)
                }
            }
        }
    }

    private fun restoreDeletedProduct(entry: ActionHistoryEntry) {
        try {
            android.util.Log.d("RestoreProduct", "productJson: ${entry.productJson}")
            val parts = entry.productJson.split("::")
            android.util.Log.d("RestoreProduct", "parts count: ${parts.size}, parts: $parts")
            if (parts.size < 3) {
                Toast.makeText(this, "Некорректные данные для восстановления", Toast.LENGTH_SHORT).show()
                return
            }
            val originalId = parts[0]
            val alreadyExists = products.any { it.id == originalId }
            if (alreadyExists) {
                Toast.makeText(this, "Продукт уже восстановлен", Toast.LENGTH_SHORT).show()
                ActionHistoryRepository.removeEntry(entry.id)
                showHistory()
                return
            }
            val expiryDate = if (parts.size > 8) parts[8] else ""
            val expiryDays = if (expiryDate.isNotEmpty()) {
                com.example.smartfrostapp.utils.calculateDaysRemaining(expiryDate)
            } else {
                parts.getOrNull(4)?.toIntOrNull() ?: 0
            }
            val restoredProduct = Product(
                id = originalId,
                name = parts.getOrNull(1) ?: "Восстановленный",
                quantity = parts.getOrNull(2) ?: "1 шт",
                category = parts.getOrNull(3) ?: "Прочее",
                expiryDays = expiryDays,
                icon = parts.getOrNull(5) ?: "📦",
                isLocked = parts.getOrNull(6)?.toBoolean() ?: false,
                manufactureDate = if (parts.size > 7) parts[7] else "",
                expiryDate = expiryDate,
                addedDate = if (parts.size > 9) parts[9] else "",
                backendId = if (parts.size > 10) parts[10].toIntOrNull() ?: 0 else 0
            )
            products.add(restoredProduct)
            ProductRepository.saveProducts(products)
            logAction(ActionType.ADDED, restoredProduct)
            ActionHistoryRepository.removeEntry(entry.id)
            showHistory()
            syncAddProductToBackend(restoredProduct)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Ошибка восстановления: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun logAction(type: ActionType, product: Product) {
        val productJson = listOf(
            product.id,
            product.name,
            product.quantity,
            product.category,
            product.expiryDays.toString(),
            product.icon,
            product.isLocked.toString(),
            product.manufactureDate,
            product.expiryDate,
            product.addedDate,
            product.backendId.toString()
        ).joinToString("::")
        ActionHistoryRepository.addEntry(ActionHistoryEntry(
            id = UUID.randomUUID().toString(),
            type = type,
            productName = product.name,
            productIcon = product.icon,
            productJson = productJson,
            timestamp = System.currentTimeMillis()
        ))
    }

    private fun showSettings() {
        val settingsBinding = ScreenSettingsBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(settingsBinding.root)

        loadUserInfo(settingsBinding)

        settingsBinding.profileItem.setOnClickListener {
            showProfile()
        }

        settingsBinding.historyItem.setOnClickListener {
            showHistory()
        }

        settingsBinding.statisticsItem.setOnClickListener {
            showStatistics()
        }

        settingsBinding.btnLogout.setOnClickListener {
            prefs.edit().apply {
                putBoolean("is_logged_in", false)
                putInt("user_id", 0)
                putString("user_token", "")
                remove("user_name")
                remove("user_email")
                apply()
            }

            isLoggedIn = false
            userId = 0
            userToken = ""
            products.clear()

            ProductRepository.init(this@MainActivity, 0)
            ActionHistoryRepository.init(this@MainActivity, 0)
            ActionHistoryRepository.clearHistory()
            PendingSyncRepository.init(this@MainActivity, 0)
            PendingSyncRepository.clearQueue()

            showLogin()
        }
    }

    private fun loadUserInfo(settingsBinding: ScreenSettingsBinding) {
        val cachedName = prefs.getString("user_name", "")
        val cachedEmail = prefs.getString("user_email", "")

        if (!cachedName.isNullOrEmpty()) {
            settingsBinding.userNameText.text = cachedName
        }
        if (!cachedEmail.isNullOrEmpty()) {
            settingsBinding.userEmailText.text = cachedEmail
        }

        if (userToken.isEmpty()) {
            if (cachedName.isNullOrEmpty()) {
                settingsBinding.userNameText.text = "Пользователь"
            }
            if (cachedEmail.isNullOrEmpty()) {
                settingsBinding.userEmailText.text = ""
            }
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val result = com.example.smartfrostapp.network.ApiClient.getUser(userToken)
            runOnUiThread {
                result.fold(
                    onSuccess = { userInfo ->
                        settingsBinding.userNameText.text = userInfo.name
                        settingsBinding.userEmailText.text = userInfo.email
                        prefs.edit().apply {
                            putString("user_name", userInfo.name)
                            putString("user_email", userInfo.email)
                            apply()
                        }
                    },
                    onFailure = { error ->
                        if (error.message == "TOKEN_EXPIRED") {
                            handleTokenExpired()
                            return@fold
                        }
                        if (cachedName.isNullOrEmpty()) {
                            settingsBinding.userNameText.text = "Пользователь"
                        }
                        if (cachedEmail.isNullOrEmpty()) {
                            settingsBinding.userEmailText.text = ""
                        }
                        android.util.Log.e("UserInfo", "Failed to load: ${error.message}")
                    }
                )
            }
        }
    }

    private fun showProfile() {
        val profileBinding = ScreenProfileBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(profileBinding.root)

        val cachedName = prefs.getString("user_name", "") ?: ""
        val cachedEmail = prefs.getString("user_email", "") ?: ""

        profileBinding.profileName.text = cachedName.ifEmpty { "Пользователь" }
        profileBinding.profileEmail.text = cachedEmail.ifEmpty { "" }

        val initial = cachedName.firstOrNull()?.uppercase() ?: "?"
        profileBinding.profileAvatarLetter.text = initial

        profileBinding.rowName.setOnClickListener {
            showEditNameDialog(profileBinding)
        }

        profileBinding.rowPassword.setOnClickListener {
            showChangePasswordDialog()
        }

        profileBinding.btnChangePhoto.setOnClickListener {
            Toast.makeText(this, "Загрузка фото пока не поддерживается", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditNameDialog(profileBinding: ScreenProfileBinding) {
        val input = EditText(this).apply {
            setText(profileBinding.profileName.text)
            hint = "Введите имя"
        }

        AlertDialog.Builder(this)
            .setTitle("Изменить имя")
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    profileBinding.profileName.text = newName
                    prefs.edit().putString("user_name", newName).apply()

                    if (userToken.isNotEmpty()) {
                        lifecycleScope.launch(Dispatchers.IO) {
                            ApiClient.updateUserName(userToken, newName)
                        }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showChangePasswordDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 0)
        }

        val oldPasswordInput = EditText(this).apply {
            hint = "Текущий пароль"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val newPasswordInput = EditText(this).apply {
            hint = "Новый пароль"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val confirmInput = EditText(this).apply {
            hint = "Подтвердите пароль"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        layout.addView(oldPasswordInput)
        layout.addView(newPasswordInput)
        layout.addView(confirmInput)

        AlertDialog.Builder(this)
            .setTitle("Сменить пароль")
            .setView(layout)
            .setPositiveButton(R.string.save) { _, _ ->
                val oldPass = oldPasswordInput.text.toString().trim()
                val newPass = newPasswordInput.text.toString().trim()
                val confirm = confirmInput.text.toString().trim()

                if (oldPass.isEmpty() || newPass.isEmpty() || confirm.isEmpty()) {
                    Toast.makeText(this, "Заполните все поля", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (newPass != confirm) {
                    Toast.makeText(this, "Пароли не совпадают", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                lifecycleScope.launch(Dispatchers.IO) {
                    val result = ApiClient.updateUserPassword(userToken, oldPass, newPass)
                    runOnUiThread {
                        result.fold(
                            onSuccess = { Toast.makeText(this@MainActivity, "Пароль изменён", Toast.LENGTH_SHORT).show() },
                            onFailure = { error -> Toast.makeText(this@MainActivity, error.message, Toast.LENGTH_SHORT).show() }
                        )
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private val requestCameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startCamera()
        } else {
            Toast.makeText(this, "Разрешение камеры необходимо для сканера", Toast.LENGTH_SHORT).show()
            binding.bottomNavigation.selectedItemId = R.id.nav_overview
        }
    }

    private fun showScanner() {
        val scannerBinding = ScreenScannerBinding.inflate(layoutInflater, binding.fragmentContainer, false)
        binding.fragmentContainer.removeAllViews()
        binding.fragmentContainer.addView(scannerBinding.root)

        scannerBinding.btnScanProduct.setOnClickListener {
            scannerBinding.btnScanProduct.setBackgroundResource(R.drawable.bg_scan_chip_active)
            scannerBinding.btnScanProduct.setTextColor(getColor(R.color.white))
            scannerBinding.btnScanReceipt.setBackgroundResource(R.drawable.bg_scan_chip_inactive)
            scannerBinding.btnScanReceipt.setTextColor(getColor(R.color.text_secondary))
        }

        scannerBinding.btnScanReceipt.setOnClickListener {
            scannerBinding.btnScanReceipt.setBackgroundResource(R.drawable.bg_scan_chip_active)
            scannerBinding.btnScanReceipt.setTextColor(getColor(R.color.white))
            scannerBinding.btnScanProduct.setBackgroundResource(R.drawable.bg_scan_chip_inactive)
            scannerBinding.btnScanProduct.setTextColor(getColor(R.color.text_secondary))
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera(scannerBinding)
        } else {
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera(scannerBinding: ScreenScannerBinding? = null) {
        val bindingToUse = scannerBinding ?: run {
            val scannerBinding2 = ScreenScannerBinding.inflate(layoutInflater, binding.fragmentContainer, false)
            binding.fragmentContainer.removeAllViews()
            binding.fragmentContainer.addView(scannerBinding2.root)

            scannerBinding2.btnScanProduct.setOnClickListener {
                scannerBinding2.btnScanProduct.setBackgroundResource(R.drawable.bg_scan_chip_active)
                scannerBinding2.btnScanProduct.setTextColor(getColor(R.color.white))
                scannerBinding2.btnScanReceipt.setBackgroundResource(R.drawable.bg_scan_chip_inactive)
                scannerBinding2.btnScanReceipt.setTextColor(getColor(R.color.text_secondary))
            }

            scannerBinding2.btnScanReceipt.setOnClickListener {
                scannerBinding2.btnScanReceipt.setBackgroundResource(R.drawable.bg_scan_chip_active)
                scannerBinding2.btnScanReceipt.setTextColor(getColor(R.color.white))
                scannerBinding2.btnScanProduct.setBackgroundResource(R.drawable.bg_scan_chip_inactive)
                scannerBinding2.btnScanProduct.setTextColor(getColor(R.color.text_secondary))
            }

            scannerBinding2
        }

        val previewView = bindingToUse.scannerPreview
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        val imageAnalysis = ImageAnalysis.Builder()
            .setTargetResolution(android.util.Size(640, 480))
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
            processImageProxy(imageProxy, bindingToUse)
        }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis)
                isScanningActive = true
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: ImageProxy, scannerBinding: ScreenScannerBinding) {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastScanTime < SCAN_INTERVAL_MS) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            lastScanTime = currentTime
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            barcodeScanner?.process(image)
                ?.addOnSuccessListener { barcodes ->
                    if (isScanningActive && barcodes.isNotEmpty()) {
                        val barcode = barcodes.first()
                        val rawValue = barcode.rawValue
                        if (!rawValue.isNullOrEmpty()) {
                            isScanningActive = false
                            runOnUiThread {
                                val isReceiptMode = scannerBinding.btnScanReceipt.currentTextColor == getColor(R.color.white)

                                if (isReceiptMode) {
                                    handleScannedReceiptQr(rawValue, scannerBinding)
                                } else {
                                    handleScannedBarcode(rawValue, scannerBinding)
                                }
                            }
                        }
                    }
                }
                ?.addOnFailureListener { e ->
                    e.printStackTrace()
                }
                ?.addOnCompleteListener {
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }

    private fun handleScannedReceiptQr(qrRaw: String, scannerBinding: ScreenScannerBinding) {
        Toast.makeText(this, "Отправляем чек на бэкенд...", Toast.LENGTH_SHORT).show()
        sendQrToBackend(qrRaw)
    }

    private fun sendQrToBackend(qrRaw: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = com.example.smartfrostapp.network.ApiClient.scanReceiptQr(userToken, userId, qrRaw)
            runOnUiThread {
                result.fold(
                    onSuccess = { backendItems ->
                        val cal = Calendar.getInstance()
                        val dateFormat = SimpleDateFormat("dd.MM.yy", Locale.getDefault())
                        val addedDate = dateFormat.format(cal.time)
                        val manufactureDate = addedDate
                        cal.add(Calendar.DAY_OF_YEAR, 7)
                        val expiryDate = dateFormat.format(cal.time)

                        val newProducts = mutableListOf<Product>()
                        for (item in backendItems) {
                            val qtyString = if (item.quantity.toDoubleOrNull()?.let { it % 1.0 == 0.0 } == true) {
                                item.quantity.toDoubleOrNull()?.toInt().toString()
                            } else {
                                item.quantity
                            }
                            val fullQuantity = "$qtyString ${item.unit}"
                            newProducts.add(
                                Product(
                                    id = UUID.randomUUID().toString(),
                                    name = item.name,
                                    quantity = fullQuantity,
                                    category = item.category ?: "Прочее",
                                    expiryDays = 7,
                                    icon = Constants.suggestIcon(item.name),
                                    manufactureDate = manufactureDate,
                                    expiryDate = expiryDate,
                                    addedDate = addedDate
                                )
                            )
                        }

                        products.addAll(newProducts)
                        ProductRepository.saveProducts(products)
                        newProducts.forEach { logAction(ActionType.ADDED, it) }

                        val backendItemsForSync = newProducts.map { np ->
                            val qtyParts = np.quantity.split(" ")
                            val qtyDouble = qtyParts[0].toDoubleOrNull() ?: 1.0
                            val unit = if (qtyParts.size > 1) qtyParts[1] else "шт"
                            val expirationStr = if (np.expiryDate.isNotEmpty()) {
                                val parts = np.expiryDate.split(".")
                                if (parts.size == 3) "20${parts[2]}-${parts[1]}-${parts[0]}" else null
                            } else null
                            com.example.smartfrostapp.network.ApiClient.BackendProductItem(
                                name = np.name,
                                quantity = qtyDouble.toString(),
                                unit = unit,
                                category = np.category,
                                expiration = expirationStr
                            )
                        }

                        lifecycleScope.launch(Dispatchers.IO) {
                            com.example.smartfrostapp.network.ApiClient.addItems(userToken, backendItemsForSync)
                        }

                        Toast.makeText(this@MainActivity, "Распознано продуктов: ${newProducts.size}", Toast.LENGTH_LONG).show()
                        binding.bottomNavigation.selectedItemId = R.id.nav_overview
                        isScanningActive = true
                    },
                    onFailure = { error ->
                        Toast.makeText(this@MainActivity, "Ошибка: ${error.message}", Toast.LENGTH_LONG).show()
                        isScanningActive = true
                    }
                )
            }
        }
    }

    private fun handleScannedBarcode(barcode: String, scannerBinding: ScreenScannerBinding) {
        val existingProduct = BarcodeRepository.getBarcodeProduct(barcode)
        if (existingProduct != null) {
            isScanningActive = false
            runOnUiThread {
                binding.bottomNavigation.selectedItemId = R.id.nav_overview
                showProductDialogFromBarcode(existingProduct)
            }
        } else {
            isScanningActive = false
            runOnUiThread {
                showProductDialogForNewBarcode(barcode)
            }
        }
    }

    private fun showManualBarcodeDialog() {
        val input = EditText(this).apply {
            hint = "Введите штрихкод"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }

        AlertDialog.Builder(this)
            .setTitle("Ручной ввод штрихкода")
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val barcode = input.text.toString().trim()
                if (barcode.isNotEmpty()) {
                    val existingProduct = BarcodeRepository.getBarcodeProduct(barcode)
                    if (existingProduct != null) {
                        showProductDialogFromBarcode(existingProduct)
                    } else {
                        showProductDialogForNewBarcode(barcode)
                    }
                } else {
                    Toast.makeText(this, "Введите номер штрихкода", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showProductDialogFromBarcode(barcodeProduct: BarcodeProduct) {
        showProductDialog(barcodeProduct = barcodeProduct)
    }

    private fun showProductDialogForNewBarcode(barcode: String) {
        showProductDialog(barcode = barcode)
    }

    override fun onDestroy() {
        super.onDestroy()
        isScanningActive = false
        if (::cameraExecutor.isInitialized) {
            cameraExecutor.shutdown()
        }
    }

    private fun syncAddProductToBackend(product: Product) {
        if (userToken.isEmpty() || !isNetworkAvailable()) {
            val productJson = JSONObject().apply {
                put("id", product.id)
                put("name", product.name)
                put("quantity", product.quantity)
                put("category", product.category)
                put("icon", product.icon)
                put("expiryDays", product.expiryDays)
                put("manufactureDate", product.manufactureDate)
                put("expiryDate", product.expiryDate)
                put("addedDate", product.addedDate)
            }.toString()
            PendingSyncRepository.addAddOperation(productJson)
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val expirationStr = if (product.expiryDate.isNotEmpty()) {
                    val parts = product.expiryDate.split(".")
                    if (parts.size == 3) "20${parts[2]}-${parts[1]}-${parts[0]}" else null
                } else null

                val qtyParts = product.quantity.split(" ")
                val qtyDouble = qtyParts[0].toDoubleOrNull() ?: 1.0
                val unit = if (qtyParts.size > 1) qtyParts[1] else "шт"

                val backendItem = com.example.smartfrostapp.network.ApiClient.BackendProductItem(
                    name = product.name,
                    quantity = qtyDouble.toString(),
                    unit = unit,
                    category = product.category,
                    expiration = expirationStr
                )

                val result = com.example.smartfrostapp.network.ApiClient.addItems(userToken, listOf(backendItem))
                result.fold(
                    onSuccess = {
                        syncProductsFromBackend()
                    },
                    onFailure = { error ->
                        android.util.Log.e("SyncAdd", "Failed: ${error.message}")
                        val productJson = JSONObject().apply {
                            put("id", product.id)
                            put("name", product.name)
                            put("quantity", product.quantity)
                            put("category", product.category)
                            put("icon", product.icon)
                            put("expiryDays", product.expiryDays)
                            put("manufactureDate", product.manufactureDate)
                            put("expiryDate", product.expiryDate)
                            put("addedDate", product.addedDate)
                        }.toString()
                        PendingSyncRepository.addAddOperation(productJson)
                    }
                )
            } catch (e: Exception) {
                android.util.Log.e("SyncAdd", "Error: ${e.message}")
                val productJson = JSONObject().apply {
                    put("id", product.id)
                    put("name", product.name)
                    put("quantity", product.quantity)
                    put("category", product.category)
                    put("icon", product.icon)
                    put("expiryDays", product.expiryDays)
                    put("manufactureDate", product.manufactureDate)
                    put("expiryDate", product.expiryDate)
                    put("addedDate", product.addedDate)
                }.toString()
                PendingSyncRepository.addAddOperation(productJson)
            }
        }
    }

    private fun syncUpdateProductToBackend(product: Product) {
        if (userToken.isEmpty() || !isNetworkAvailable() || product.backendId == 0) {
            val changesJson = JSONObject().apply {
                put("name", product.name)
                put("quantity", product.quantity)
                put("category", product.category)
                put("icon", product.icon)
                put("expiryDays", product.expiryDays)
                put("manufactureDate", product.manufactureDate)
                put("expiryDate", product.expiryDate)
            }.toString()
            PendingSyncRepository.addUpdateOperation(product.backendId, changesJson)
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val expirationStr = if (product.expiryDate.isNotEmpty()) {
                    val parts = product.expiryDate.split(".")
                    if (parts.size == 3) "20${parts[2]}-${parts[1]}-${parts[0]}" else null
                } else null

                val qtyParts = product.quantity.split(" ")
                val qtyDouble = qtyParts[0].toDoubleOrNull() ?: 1.0
                val unit = if (qtyParts.size > 1) qtyParts[1] else "шт"

                val changes = mutableMapOf<String, Any>()
                changes["name"] = product.name
                changes["quantity"] = qtyDouble
                changes["unit"] = unit
                changes["category"] = product.category
                if (expirationStr != null) changes["expiration"] = expirationStr

                val result = com.example.smartfrostapp.network.ApiClient.updateItems(userToken, listOf(Pair(product.backendId, changes)))
                result.fold(
                    onSuccess = { android.util.Log.d("SyncUpdate", "Updated: $it") },
                    onFailure = { error ->
                        android.util.Log.e("SyncUpdate", "Failed: ${error.message}")
                        val changesJson = JSONObject().apply {
                            put("name", product.name)
                            put("quantity", product.quantity)
                            put("category", product.category)
                            put("icon", product.icon)
                            put("expiryDays", product.expiryDays)
                            put("manufactureDate", product.manufactureDate)
                            put("expiryDate", product.expiryDate)
                        }.toString()
                        PendingSyncRepository.addUpdateOperation(product.backendId, changesJson)
                    }
                )
            } catch (e: Exception) {
                android.util.Log.e("SyncUpdate", "Error: ${e.message}")
                val changesJson = JSONObject().apply {
                    put("name", product.name)
                    put("quantity", product.quantity)
                    put("category", product.category)
                    put("icon", product.icon)
                    put("expiryDays", product.expiryDays)
                    put("manufactureDate", product.manufactureDate)
                    put("expiryDate", product.expiryDate)
                }.toString()
                PendingSyncRepository.addUpdateOperation(product.backendId, changesJson)
            }
        }
    }

    private fun syncDeleteProductToBackend(backendId: Int) {
        if (userToken.isEmpty() || !isNetworkAvailable() || backendId == 0) {
            PendingSyncRepository.addDeleteOperation(backendId)
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val result = com.example.smartfrostapp.network.ApiClient.deleteItems(userToken, listOf(backendId))
                result.fold(
                    onSuccess = { android.util.Log.d("SyncDelete", "Deleted: $it") },
                    onFailure = { error ->
                        android.util.Log.e("SyncDelete", "Failed: ${error.message}")
                        PendingSyncRepository.addDeleteOperation(backendId)
                    }
                )
            } catch (e: Exception) {
                android.util.Log.e("SyncDelete", "Error: ${e.message}")
                PendingSyncRepository.addDeleteOperation(backendId)
            }
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun flushPendingSync() {
        if (userToken.isEmpty() || !isNetworkAvailable() || !PendingSyncRepository.hasPendingOperations()) return

        lifecycleScope.launch(Dispatchers.IO) {
            val queue = PendingSyncRepository.loadQueue()
            if (queue.length() == 0) return@launch

            val addOperations = mutableListOf<com.example.smartfrostapp.network.ApiClient.BackendProductItem>()
            val updateOperations = mutableListOf<Pair<Int, Map<String, Any>>>()
            val deleteIds = mutableListOf<Int>()

            for (i in 0 until queue.length()) {
                val op = queue.getJSONObject(i)
                val type = op.optString("type", "")
                when (type) {
                    "add" -> {
                        val productJsonStr = op.optString("product", "")
                        if (productJsonStr.isEmpty()) continue
                        val productJson = try { JSONObject(productJsonStr) } catch (e: Exception) { continue }
                        val expirationStr = productJson.optString("expiryDate", "").let { expDate ->
                            if (expDate.isNotEmpty()) {
                                val parts = expDate.split(".")
                                if (parts.size == 3) "20${parts[2]}-${parts[1]}-${parts[0]}" else null
                            } else null
                        }
                        val qtyStr = productJson.optString("quantity", "1 шт")
                        val qtyParts = qtyStr.split(" ")
                        val qtyDouble = qtyParts[0].toDoubleOrNull() ?: 1.0
                        val unit = if (qtyParts.size > 1) qtyParts[1] else "шт"

                        addOperations.add(
                            com.example.smartfrostapp.network.ApiClient.BackendProductItem(
                                name = productJson.optString("name", ""),
                                quantity = qtyDouble.toString(),
                                unit = unit,
                                category = productJson.optString("category", "Прочее"),
                                expiration = expirationStr
                            )
                        )
                    }
                    "update" -> {
                        val backendId = op.optInt("backendId", 0)
                        val changesJsonStr = op.optString("changes", "")
                        if (changesJsonStr.isEmpty() || backendId == 0) continue
                        val changesJson = try { JSONObject(changesJsonStr) } catch (e: Exception) { continue }
                        val changes = mutableMapOf<String, Any>()
                        changesJson.keys().forEach { key ->
                            changes[key] = changesJson.get(key)
                        }
                        if (changes.isNotEmpty()) {
                            updateOperations.add(Pair(backendId, changes))
                        }
                    }
                    "delete" -> {
                        val backendId = op.optInt("backendId", 0)
                        if (backendId > 0) {
                            deleteIds.add(backendId)
                        }
                    }
                }
            }

            var success = true

            if (addOperations.isNotEmpty()) {
                val addResult = com.example.smartfrostapp.network.ApiClient.addItems(userToken, addOperations)
                if (addResult.isFailure) success = false
            }

            if (updateOperations.isNotEmpty()) {
                val updateResult = com.example.smartfrostapp.network.ApiClient.updateItems(userToken, updateOperations)
                if (updateResult.isFailure) success = false
            }

            if (deleteIds.isNotEmpty()) {
                val deleteResult = com.example.smartfrostapp.network.ApiClient.deleteItems(userToken, deleteIds)
                if (deleteResult.isFailure) success = false
            }

            if (success) {
                PendingSyncRepository.clearQueue()
                runOnUiThread {
                    syncProductsFromBackend()
                }
            }
        }
    }

    private fun performBackendLogin(
        emailValue: String,
        passwordValue: String,
        onResult: (Int?, String?, String) -> Unit
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = com.example.smartfrostapp.network.ApiClient.login(emailValue, passwordValue)
            runOnUiThread {
                result.fold(
                    onSuccess = { authResponse ->
                        onResult(authResponse.userId, authResponse.token, "success")
                    },
                    onFailure = { error ->
                        onResult(null, null, error.message ?: "Ошибка сети")
                    }
                )
            }
        }
    }

    private fun loadUserInfoFromBackend(token: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = com.example.smartfrostapp.network.ApiClient.getUser(token)
            runOnUiThread {
                result.fold(
                    onSuccess = { userInfo ->
                        prefs.edit().apply {
                            putString("user_name", userInfo.name)
                            putString("user_email", userInfo.email)
                            apply()
                        }
                    },
                    onFailure = { error ->
                        android.util.Log.e("LoadUserInfo", "Failed: ${error.message}")
                    }
                )
            }
        }
    }

    // Запоминаем открытую вкладку перед тем, как экран перевернется
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("SAVED_TAB", binding.bottomNavigation.selectedItemId)
    }

    private fun handleTokenExpired() {
        runOnUiThread {
            Toast.makeText(this, "Сессия истекла, войдите снова", Toast.LENGTH_SHORT).show()
            prefs.edit().apply {
                putBoolean("is_logged_in", false)
                putInt("user_id", 0)
                putString("user_token", "")
                remove("user_name")
                remove("user_email")
                apply()
            }

            isLoggedIn = false
            userId = 0
            userToken = ""
            products.clear()

            ProductRepository.init(this@MainActivity, 0)
            ActionHistoryRepository.init(this@MainActivity, 0)
            ActionHistoryRepository.clearHistory()
            PendingSyncRepository.init(this@MainActivity, 0)
            PendingSyncRepository.clearQueue()

            showLogin()
        }
    }

} // Конец класса MainActivity

