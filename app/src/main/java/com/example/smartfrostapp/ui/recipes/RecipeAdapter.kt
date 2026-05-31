package com.example.smartfrostapp.ui.recipes

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.smartfrostapp.R
import com.example.smartfrostapp.network.ApiClient

class RecipeAdapter(
    private var recipes: List<ApiClient.RecipeResponse>,
    private val onRecipeClick: (ApiClient.RecipeResponse) -> Unit
) : RecyclerView.Adapter<RecipeAdapter.RecipeViewHolder>() {

    inner class RecipeViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: TextView = view.findViewById(R.id.recipe_icon)
        val name: TextView = view.findViewById(R.id.recipe_name)
        val meta: TextView = view.findViewById(R.id.recipe_meta)
        val description: TextView = view.findViewById(R.id.recipe_description)
        val matchLabel: TextView = view.findViewById(R.id.recipe_match_label)
        val matchProgress: ProgressBar = view.findViewById(R.id.recipe_match_progress)
        val aiBadge: TextView = view.findViewById(R.id.recipe_ai_badge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecipeViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_recipe, parent, false)
        return RecipeViewHolder(view)
    }

    override fun onBindViewHolder(holder: RecipeViewHolder, position: Int) {
        val recipe = recipes[position]
        holder.icon.text = recipe.icon
        holder.name.text = recipe.name
        holder.meta.text = "${recipe.cookTimeMinutes} мин · ${recipe.servings} порц."
        holder.description.text = recipe.description
        holder.aiBadge.visibility = if (recipe.isAiGenerated) View.VISIBLE else View.GONE

        val totalIngredients = recipe.ingredients.size
        val missingCount = recipe.missingIngredients.size
        val matchedCount = totalIngredients - missingCount
        holder.matchLabel.text = "$matchedCount из $totalIngredients ингредиентов"

        val progressColor = when {
            recipe.matchPercent >= 80 -> Color.parseColor("#4CAF50")
            recipe.matchPercent >= 50 -> Color.parseColor("#FFC107")
            else -> Color.parseColor("#F44336")
        }
        holder.matchProgress.progressTintList = android.content.res.ColorStateList.valueOf(progressColor)
        holder.matchProgress.progress = recipe.matchPercent

        holder.itemView.setOnClickListener {
            onRecipeClick(recipe)
        }
    }

    override fun getItemCount() = recipes.size

    fun updateRecipes(newRecipes: List<ApiClient.RecipeResponse>) {
        recipes = newRecipes
        notifyDataSetChanged()
    }
}