import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'

import { login, register } from '../../api/endpoints'
import { useAuth } from '../../auth'
import { safeNext } from '../../paths'
import { AuthArt } from '../../components/home'
import { ErrorBox, Field } from '../../components/ui'
import { useAction } from '../../useAsync'

/** /register (17.11): tạo tài khoản CUSTOMER rồi đăng nhập luôn. */
export function Register() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const { signIn } = useAuth()
  const [form, setForm] = useState({ fullName: '', email: '', password: '' })
  const action = useAction()

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const token = await action.run(async () => {
      await register(form.email.trim(), form.password, form.fullName.trim())
      return login(form.email.trim(), form.password)
    })
    if (token) {
      signIn(token.accessToken)
      navigate(safeNext(params.get('next')), { replace: true })
    }
  }

  const set = (field: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm((f) => ({ ...f, [field]: e.target.value }))
  const err = (f: string) => action.error?.fieldError(f)

  return (
    <div className="auth-wrap">
      <AuthArt />
      <section className="card stack auth-card">
      <h1>{t('auth.registerTitle')}</h1>
      <ErrorBox error={action.error} />
      <form className="stack" onSubmit={onSubmit}>
        <Field id="fullName" label={t('auth.fullName')} error={err('fullName')}>
          <input id="fullName" value={form.fullName} onChange={set('fullName')} required maxLength={100} autoComplete="name" />
        </Field>
        <Field id="email" label={t('auth.email')} error={err('email')}>
          <input id="email" type="email" value={form.email} onChange={set('email')} required autoComplete="email" />
        </Field>
        <Field id="password" label={t('auth.password')} error={err('password')}>
          <input id="password" type="password" value={form.password} onChange={set('password')} required minLength={8}
            maxLength={72} autoComplete="new-password" aria-describedby="password-hint" />
          <small id="password-hint" className="muted">{t('auth.passwordHint')}</small>
        </Field>
        <button className="btn btn-primary" type="submit" disabled={action.busy}>
          {action.busy ? t('common.sending') : t('auth.register')}
        </button>
      </form>
      <p>{t('auth.haveAccount')} <Link to="/login">{t('auth.login')}</Link></p>
    </section>
    </div>
  )
}
