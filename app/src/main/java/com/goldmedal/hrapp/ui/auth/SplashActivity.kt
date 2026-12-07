package com.goldmedal.hrapp.ui.auth

import android.animation.Animator
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Observer
import com.goldmedal.hrapp.R
import com.goldmedal.hrapp.data.db.entities.User
import com.goldmedal.hrapp.data.model.InitialApiData
import com.goldmedal.hrapp.databinding.ActivitySplashBinding
import com.goldmedal.hrapp.ui.dashboard.DashboardActivity
import com.goldmedal.hrapp.util.toast
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class SplashActivity : AppCompatActivity(), AuthListener<Any> {

    private val viewModel: LoginViewModel by viewModels()
    private lateinit var binding: ActivitySplashBinding

    private val splashJson = arrayOf(R.raw.splash_1, R.raw.splash_2, R.raw.splash_3)
    private var initialApiCalled = false
    private var isVideoCompleted = false
    private var initialApiSuccess = false
    private var initialApiFailed = false
    private var failureMessage: String? = null
    private var isActive: Boolean? = true
    private var forceUpdate: Boolean? = false
    private var playStoreVersionCode: Int = 0

    private var strUserPasswordOnServer: String? = ""

    private var user: User? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        viewModel.authListener = this

        startApi()
    }

    override fun onResume() {
        super.onResume()
        binding.lottie.setAnimation(splashJson.random())
        binding.lottie.playAnimation()

        binding.lottie.addAnimatorListener(object : Animator.AnimatorListener {

            override fun onAnimationStart(p0: Animator) {}

            override fun onAnimationEnd(p0: Animator) {
                isVideoCompleted = true
                if (!initialApiCalled) {
                    startApi()
                }

                if (initialApiSuccess) {
                    userAccountStatus()
                } else if (initialApiFailed) {
                    handleApiFailure()
                }
            }

            override fun onAnimationCancel(p0: Animator) {}

            override fun onAnimationRepeat(p0: Animator) {}

        })
    }

    private fun startApi() {
        viewModel.getLoggedInUser().observe(this@SplashActivity, Observer { user ->
            this.user = user
            if (!initialApiSuccess) {
                viewModel.initialApi(userId = user?.UserID ?: 0)
            } else {
                LoginActivity.start(this@SplashActivity)
                finish()
            }

        })
        initialApiCalled = true
    }

    private fun comparePassword() {
        val savedPasswordOnDevice = viewModel.getUserPassword()

        //Password was not found re-direct to Login screen
        if (savedPasswordOnDevice == null) {
            viewModel.logoutUser()
        } else {
            if (strUserPasswordOnServer == savedPasswordOnDevice) {
                //Account is Active,Proceed
                Intent(this@SplashActivity, DashboardActivity::class.java).also {
                    it.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
                    startActivity(it)
                }
            } else {
                //User has been compromised
                viewModel.logoutUser()
            }
        }

    }

    private fun userAccountStatus() {
        val isIntroScreenShown = viewModel.isIntroInit()
        if (isIntroScreenShown) {
            if (user != null) {
                if (isActive == true) {
                    //Check If Password was changed
                    comparePassword()
                } else {
                    //Impostor was Ejected
                    toast("${user?.FirstName}, Your Account has been Disabled.")
                    viewModel.logoutUser()
                }
            } else {
                LoginActivity.start(this@SplashActivity)
                finish()
            }
        } else {
            IntroActivity.start(this@SplashActivity)
            finish()
        }
    }

    private fun handleApiFailure() {
        val isIntroScreenShown = viewModel.isIntroInit()
        if (!isIntroScreenShown) {
            IntroActivity.start(this@SplashActivity)
            finish()
            return
        }

        if (user != null && viewModel.getUserPassword() != null) {
            // User is logged in locally and has saved credentials.
            // Do NOT logout user on network failure; allow offline access to dashboard.
            failureMessage?.let { toast(it) }
            Intent(this@SplashActivity, DashboardActivity::class.java).also {
                it.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
                startActivity(it)
            }
        } else {
            // User is not logged in or has no saved password, delegate to normal flow
            failureMessage?.let { toast(it) }
            userAccountStatus()
        }
    }

    override fun onStarted() {}

    override fun onSuccess(_object: List<Any?>) {
        val data = _object as List<InitialApiData>?
        isActive = data?.get(0)?.isActive
        strUserPasswordOnServer = data?.get(0)?.Password ?: ""
        forceUpdate = data?.get(0)?.forceUpdate
        playStoreVersionCode = data?.get(0)?.VersionCode?.toInt() ?: 0
        val versionName = data?.get(0)?.VersionName
        val isCFUser = data?.get(0)?.IsCFSUser
        Log.d("TAG", "Is CF User - $isCFUser")

        viewModel.saveInitialData(
            playStoreVersionCode, versionName, isActive ?: true,
            forceUpdate ?: false, isCFUser ?: false
        )
        initialApiSuccess = true
        if (isVideoCompleted) {
            userAccountStatus()
        }
    }

    override fun onFailure(message: String) {
        initialApiFailed = true
        failureMessage = message
        if (isVideoCompleted) {
            handleApiFailure()
        }
    }

    override fun setCaptcha(strCaptcha: String) {}

    companion object {
        private const val TAG = "SplashActivity"

    }
}
