import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { login as loginApi } from '../api/auth.js';
import { setUnauthorizedHandler } from '../api/client.js';

const AuthContext = createContext(null);

function readUser() {
  const raw = sessionStorage.getItem('user');
  return raw ? JSON.parse(raw) : null;
}

export function AuthProvider({ children }) {
  const [user, setUser] = useState(readUser);

  const logout = useCallback(() => {
    sessionStorage.removeItem('token');
    sessionStorage.removeItem('user');
    setUser(null);
  }, []);

  useEffect(() => setUnauthorizedHandler(logout), [logout]);

  const login = async (username, password) => {
    const { token, ...profile } = await loginApi(username, password);
    sessionStorage.setItem('token', token);
    sessionStorage.setItem('user', JSON.stringify(profile));
    setUser(profile);
    return profile;
  };

  return <AuthContext.Provider value={{ user, login, logout }}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  return useContext(AuthContext);
}
