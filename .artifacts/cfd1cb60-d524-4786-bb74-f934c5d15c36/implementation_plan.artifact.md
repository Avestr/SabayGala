# Google Sign-In & Login UI Improvement Plan

Improve the Login UI to match the reference design and automate the Firebase user profile creation for Google Sign-In.

## Proposed Changes

### UI Enhancements (`:app`)

#### [NEW] [bg_capsule_green.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/drawable/bg_capsule_green.xml)
- Create a green capsule-shaped background for the Login button.

#### [NEW] [bg_capsule_white.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/drawable/bg_capsule_white.xml)
- Create a white capsule-shaped background for the Google Sign-In button.

#### [NEW] [ic_google_logo.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/drawable/ic_google_logo.xml)
- Add a vector drawable for the Google logo to be used in the sign-in button.

#### [MODIFY] [activity_login.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/layout/activity_login.xml)
- Update the layout to match the reference:
  - Adjust tagline text size and alignment.
  - Update Login and Google buttons to use the new capsule backgrounds.
  - Add the Google icon to the Google Sign-In button.
  - Refine spacing and colors to match the "nature" theme.

### Logic Enhancements (`:app`)

#### [MODIFY] [LoginActivity.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/LoginActivity.kt)
- Update `firebaseAuthWithGoogle` to automatically create a basic profile in the Firebase Realtime Database (`hikers` node) if it doesn't already exist.
- This avoids redirecting the user to the signup screen if they just want to get started, while still allowing them to complete their full profile later.

## Verification Plan

### Manual Verification
- Deploy the app to a device/emulator.
- Verify the Login screen UI matches the reference image.
- Perform Google Sign-In with a new account.
- Verify that a new entry is created in the Firebase Realtime Database under the `hikers` node with the user's name and email.
- Verify that a returning user is correctly navigated to the Main screen.
