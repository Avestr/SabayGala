# Fix Profile Picture Reflection and Avatar Icon Navigation

This plan addresses two issues:
1. The profile picture not reflecting in the profile timeline (Profile header).
2. The avatar icon in the Home screen navigating to the wrong destination ("My Feed" instead of "User Profile").

## Proposed Changes

### [Home Fragment]

#### [MODIFY] [HomeFragment.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/fragments/HomeFragment.kt)
- Update `composerAvatar` click listener to navigate to `R.id.nav_profile` instead of `R.id.nav_user_timeline`.
- This ensures that clicking your own avatar takes you to your full profile page rather than just a simple post list.

### [Profile Fragment]

#### [MODIFY] [ProfileFragment.kt](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/java/com/example/sabaygala/fragments/ProfileFragment.kt)
- Update `setupUI` to show the user's name in the toolbar title for better UX.
- Enhance `loadUserData` to robustly load the profile picture using Glide with `circleCrop()` for consistency with other UI elements.
- Add a fallback to load the profile image from Firebase Auth if the database record is not yet synced for the current user.
- Update internal navigation (clicking avatars in the timeline) to use `findNavController()` if possible, or maintain consistency with the `nav_profile` destination.

#### [MODIFY] [fragment_profile.xml](file:///C:/Users/jelli/AndroidStudioProjects/SabayGala/app/src/main/res/layout/fragment_profile.xml)
- Update `profile_image_large` to use the `@style/CircleImageView` for a better visual representation of the avatar.

## Verification Plan

### Manual Verification
- Deploy the app to a device/emulator.
- Navigate to the Home screen and click the avatar icon next to the "What's on your mind?" composer.
- Verify that it opens the Profile screen (with header stats) and the title shows the user's name or "My Profile".
- Verify that the profile picture in the header matches the one shown in posts.
- Edit the profile and change the photo, then verify it reflects immediately in the profile header.
