package io.github.romanvht.byedpi.fragments

import android.content.DialogInterface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.romanvht.byedpi.R
import io.github.romanvht.byedpi.data.Profile
import io.github.romanvht.byedpi.services.NativeEngine
import io.github.romanvht.byedpi.services.TestService
import io.github.romanvht.byedpi.utility.ProfileUtils
import io.github.romanvht.byedpi.utility.SettingsUtils
import io.github.romanvht.byedpi.utility.applyProfilePreferences

class ProfilesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        applyProfilePreferences()
        setPreferenceScreen(preferenceManager.createPreferenceScreen(requireContext()))
        buildPreferences()
    }

    private fun buildPreferences() {
        val context = requireContext()
        val screen = preferenceScreen
        screen.removeAll()

        screen.addPreference(
            Preference(context).apply {
                title = getString(R.string.profile_create)
                icon = context.getDrawable(R.drawable.ic_add)
                setIconSpaceReserved(false)
                setOnPreferenceClickListener {
                    showNameDialog(R.string.profile_create, "") { name ->
                        if (!checkServiceStopped()) return@showNameDialog
                        val profile = ProfileUtils.createProfile(context, name)
                        Toast.makeText(
                            context,
                            getString(R.string.profile_created, profile.name),
                            Toast.LENGTH_SHORT
                        ).show()
                        SettingsUtils.switchProfile(context, profile.id)
                        activity?.recreate()
                    }
                    true
                }
            }
        )

        val activeId = ProfileUtils.getActiveProfileId(context)
        ProfileUtils.getProfiles(context).forEach { profile ->
            screen.addPreference(
                Preference(context).apply {
                    title = profile.name
                    icon = context.getDrawable(R.drawable.ic_profile)
                    setIconSpaceReserved(false)
                    if (profile.id == activeId) {
                        summary = getString(R.string.profile_current)
                    }
                    setOnPreferenceClickListener {
                        showProfileActions(profile)
                        true
                    }
                }
            )
        }
    }

    private fun showProfileActions(profile: Profile) {
        val context = requireContext()
        val profiles = ProfileUtils.getProfiles(context)
        val activeId = ProfileUtils.getActiveProfileId(context)
        val actions = mutableListOf<Pair<String, () -> Unit>>()

        if (profile.id != activeId) {
            actions.add(getString(R.string.profile_select) to {
                switchProfile(profile)
            })
        }
        actions.add(getString(R.string.profile_rename) to {
            showNameDialog(R.string.profile_rename, profile.name, excludeId = profile.id) { name ->
                if (ProfileUtils.renameProfile(context, profile.id, name)) {
                    buildPreferences()
                }
            }
        })
        if (profiles.size > 1) {
            actions.add(getString(R.string.profile_delete) to {
                confirmDeleteProfile(profile)
            })
        }

        AlertDialog.Builder(context)
            .setTitle(profile.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                actions[which].second()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun switchProfile(profile: Profile) {
        if (!checkServiceStopped()) return
        val context = requireContext()
        SettingsUtils.switchProfile(context, profile.id)
        Toast.makeText(
            context,
            getString(R.string.profile_switched, profile.name),
            Toast.LENGTH_SHORT
        ).show()
        activity?.recreate()
    }

    private fun confirmDeleteProfile(profile: Profile) {
        if (profile.id == ProfileUtils.getActiveProfileId(requireContext()) && !checkServiceStopped()) {
            return
        }
        val context = requireContext()
        AlertDialog.Builder(context)
            .setTitle(R.string.profile_delete)
            .setMessage(getString(R.string.profile_delete_confirmation, profile.name))
            .setPositiveButton(R.string.profile_delete) { _, _ ->
                val wasActive = profile.id == ProfileUtils.getActiveProfileId(context)
                if (!ProfileUtils.deleteProfile(context, profile.id)) return@setPositiveButton
                Toast.makeText(context, R.string.profile_deleted, Toast.LENGTH_SHORT).show()
                if (wasActive) {
                    SettingsUtils.applyActiveProfile(context)
                    activity?.recreate()
                } else {
                    buildPreferences()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showNameDialog(
        @StringRes title: Int,
        initialName: String,
        excludeId: String? = null,
        onConfirm: (String) -> Unit
    ) {
        val context = requireContext()
        val input = EditText(context).apply {
            hint = getString(R.string.profile_name_hint)
            setText(initialName)
            setSelection(text.length)
        }
        val padding = (24 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            addView(
                input,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(container)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text.toString().trim()
                when {
                    name.isEmpty() -> Toast.makeText(
                        context,
                        R.string.profile_name_empty,
                        Toast.LENGTH_SHORT
                    ).show()

                    ProfileUtils.profileNameExists(context, name, excludeId) -> Toast.makeText(
                        context,
                        R.string.profile_name_exists,
                        Toast.LENGTH_SHORT
                    ).show()

                    else -> {
                        dialog.dismiss()
                        onConfirm(name)
                    }
                }
            }
        }
        dialog.show()
        input.requestFocus()
    }

    private fun checkServiceStopped(): Boolean {
        val context = requireContext()
        if (TestService.isRunning) {
            Toast.makeText(context, R.string.test_unavailable, Toast.LENGTH_SHORT).show()
            return false
        }
        if (NativeEngine.running(context) != null) {
            Toast.makeText(context, R.string.settings_unavailable, Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }
}
