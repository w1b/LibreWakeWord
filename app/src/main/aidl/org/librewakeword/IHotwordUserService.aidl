package org.librewakeword;

interface IHotwordUserService {
    oneway void startSession(boolean adoptPermissions, boolean selectService) = 1;
    void destroy() = 16777114;
}
